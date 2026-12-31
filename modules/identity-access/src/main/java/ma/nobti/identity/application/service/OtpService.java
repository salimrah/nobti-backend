package ma.nobti.identity.application.service;


import ma.nobti.identity.domain.port.OtpCodeEncoder;
import ma.nobti.identity.domain.port.OtpCodeGenerator;
import ma.nobti.identity.domain.port.OtpTargetNormalizer;
import ma.nobti.identity.domain.port.RateLimiterService;
import ma.nobti.shared.domain.exception.MessageNotSentException;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.event.OtpFailedEvent;
import ma.nobti.identity.domain.event.OtpInitiatedEvent;
import ma.nobti.identity.domain.event.OtpVerifiedEvent;
import ma.nobti.identity.domain.exception.AttemptsExhaustedException;
import ma.nobti.identity.domain.exception.ChallengeNotFoundException;
import ma.nobti.identity.domain.exception.InvalidCodeException;
import ma.nobti.identity.domain.exception.TooManyRequestsException;
import ma.nobti.identity.domain.model.OtpChallenge;
import ma.nobti.identity.domain.model.OtpChallengeStatus;
import ma.nobti.identity.domain.model.OtpChannel;
import ma.nobti.identity.domain.model.OtpConfig;
import ma.nobti.identity.domain.port.OtpChallengeRepository;
import org.springframework.stereotype.Service;
import ma.nobti.shared.IdempotencyCache;
import ma.nobti.shared.domain.event.EventBus;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;

@Service
@RequiredArgsConstructor
public class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);
    private static final String IN_PROGRESS = "IN_PROGRESS:";
    private static final String FAILED = "FAILED";

    private final OtpChallengeRepository repository;
    private final RateLimiterService rateLimiter;
    private final MeterRegistry meterRegistry;
    private final OtpSenderRegistry otpSenderRegistry;
    private final OtpCodeEncoder otpEncoder ;
    private final OtpCodeGenerator<String> otpCodeGenerator;
    private final OtpTargetNormalizer otpTargetNormalizer;
    private final OtpConfig otpConfig;
    private final IdempotencyCache idempotencyCache;
    private final EventBus eventBus;

    public String startChallenge(String targetRaw, OtpChannel channel, String purpose, Locale locale, String idempotencyKey) {
        String target = otpTargetNormalizer.normalize(targetRaw, channel);
        // The rate-limit key must NOT include the caller-supplied purpose, otherwise an attacker
        // could rotate purpose values to bypass the per-target send limit.
        String rateKey = "rl:otp:send:" + channel + ":" + target;
        if (!rateLimiter.tryConsume(rateKey, 1)) throw new TooManyRequestsException("Too many requests. Try again later.");

        // One count for all channels, so that switching between them does not help.
        if (!rateLimiter.tryConsumeHourly("rl:otp:send:hour:" + target, otpConfig.sendPerTargetPerHour())) {
            throw new TooManyRequestsException("Too many requests. Try again later.");
        }

        // The key only counts for the same target: someone else's key must not return their challenge.
        String idemKey = idempotencyKey != null
                ? "idem:otp:start:" + DigestUtils.sha256Hex(channel + ":" + target + ":" + idempotencyKey) : null;
        if (idemKey != null) {
            String mine = IN_PROGRESS + UUID.randomUUID();
            String existing = idempotencyCache.putIfAbsent(idemKey, mine, 60);
            if (FAILED.equals(existing)) {
                throw new MessageNotSentException(null);
            }
            if (existing != null && existing.startsWith(IN_PROGRESS) && !existing.equals(mine)) {
                throw new IllegalStateException("This request is still being processed");
            }
            if (existing != null && !existing.equals(mine)) {
                return existing;
            }
        }

        String code = otpCodeGenerator.generate(otpConfig.defaultOtpLength());
        var challenge = OtpChallenge.builder()
                .id(UUID.randomUUID().toString())
                .target(target)
                .channel(channel)
                .purpose(purpose)
                .codeHash(otpEncoder.encode(code))
                .attempts(0)
                .maxAttempts(otpConfig.maxAttempts())
                .status(OtpChallengeStatus.PENDING)
                .build();

        repository.save(challenge, otpConfig.ttl());
        try {
            otpSenderRegistry.get(channel).sendOtp(target, code, locale);
        } catch (Exception e) {
            repository.delete(challenge.getId());
            if (idemKey != null) {
                idempotencyCache.set(idemKey, FAILED, 60);
            }
            throw new MessageNotSentException(e);
        }
        meterRegistry.counter("otp.sent", "channel", channel.name(), "purpose", purpose).increment();
        eventBus.publish(new OtpInitiatedEvent(channel.name(), purpose));
        log.info("OTP challenge started: id={}, channel={}, purpose={}", challenge.getId(), channel, purpose);
        if (idemKey != null) {
            idempotencyCache.set(idemKey, challenge.getId(), 300);
        }
        return challenge.getId();
    }

    public OtpVerificationResult verify(String challengeId, String code) {
        var challenge = repository.find(challengeId).orElseThrow(() -> new ChallengeNotFoundException("Challenge not found"));

        String rateKey = "rl:otp:verify:" + challenge.getChannel() + ":" + challenge.getTarget();
        if (!rateLimiter.tryConsume(rateKey, 1)
                || !rateLimiter.tryConsumeHourly("rl:otp:verify:hour:" + challenge.getTarget(),
                        otpConfig.verifyPerTargetPerHour())) {
            throw new TooManyRequestsException("Too many requests. Try again later.");
        }

        if (challenge.getStatus() != OtpChallengeStatus.PENDING) throw new InvalidCodeException("Challenge is not pending");

        // Atomic increment: concurrent guesses must not each read the same stale attempt count.
        int attempts = repository.incrementAttempts(challenge.getId(), otpConfig.ttl());
        if (attempts > challenge.getMaxAttempts()) throw new AttemptsExhaustedException("Too many attempts");

        boolean ok = otpEncoder.matches(code, challenge.getCodeHash());
        if (!ok) {
            int remaining = Math.max(0, challenge.getMaxAttempts() - attempts);
            meterRegistry.counter("otp.verify.fail", "channel", challenge.getChannel().name()).increment();
            eventBus.publish(new OtpFailedEvent("Invalid code"));
            String msg = remaining > 0
                    ? "Invalid code — " + remaining + " attempt" + (remaining == 1 ? "" : "s") + " remaining"
                    : "Invalid code — no attempts remaining";
            throw new InvalidCodeException(msg);
        }
        String target = challenge.getTarget();
        if (repository.delete(challenge.getId())) {
            meterRegistry.counter("otp.verify.success", "channel", challenge.getChannel().name()).increment();
            eventBus.publish(new OtpVerifiedEvent(challenge.getChannel().name()));
        }
        return new OtpVerificationResult(target, challenge.getChannel());
    }

}