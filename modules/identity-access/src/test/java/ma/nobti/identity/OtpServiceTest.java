package ma.nobti.identity;

import ma.nobti.identity.application.service.OtpSenderRegistry;
import ma.nobti.identity.application.service.OtpService;
import ma.nobti.identity.domain.port.OtpCodeEncoder;
import ma.nobti.identity.domain.port.OtpCodeGenerator;
import ma.nobti.identity.domain.port.OtpSender;
import ma.nobti.identity.domain.port.OtpTargetNormalizer;
import ma.nobti.identity.domain.port.RateLimiterService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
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
import ma.nobti.shared.IdempotencyCache;
import ma.nobti.shared.domain.event.EventBus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    @Mock OtpChallengeRepository repository;
    @Mock RateLimiterService rateLimiter;
    @Mock MeterRegistry meterRegistry;
    @Mock OtpSenderRegistry otpSenderRegistry;
    @Mock OtpCodeEncoder otpEncoder;
    @Mock OtpCodeGenerator<String> otpCodeGenerator;
    @Mock OtpTargetNormalizer otpTargetNormalizer;
    @Mock OtpConfig otpConfig;
    @Mock IdempotencyCache idempotencyCache;
    @Mock EventBus eventBus;
    @Mock OtpSender otpSender;
    @Mock Counter counter;

    private OtpService service;

    @BeforeEach
    void setUp() {
        service = new OtpService(repository, rateLimiter, meterRegistry, otpSenderRegistry,
                otpEncoder, otpCodeGenerator, otpTargetNormalizer, otpConfig,
                idempotencyCache, eventBus);
    }

    @Test
    @DisplayName("Start challenge success — normalizes target, saves, sends OTP")
    void startChallenge_success() {
        var target = "+212600000000";
        var normalized = "+212600000001";
        var code = "123456";
        var challengeId = "challenge-1";

        when(otpTargetNormalizer.normalize(target, OtpChannel.SMS)).thenReturn(normalized);
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        when(otpCodeGenerator.generate(anyInt())).thenReturn(code);
        when(otpEncoder.encode(code)).thenReturn("encoded");
        when(otpConfig.defaultOtpLength()).thenReturn(6);
        when(otpConfig.maxAttempts()).thenReturn(5);
        when(otpConfig.ttl()).thenReturn(Duration.ofMinutes(5));
        when(otpSenderRegistry.get(OtpChannel.SMS)).thenReturn(otpSender);
        when(meterRegistry.counter(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(counter);

        var result = service.startChallenge(target, OtpChannel.SMS, "LOGIN", Locale.ENGLISH, null);

        assertThat(result).isNotNull();
        verify(repository).save(any(OtpChallenge.class), any(Duration.class));
        verify(otpSender).sendOtp(normalized, code, Locale.ENGLISH);
        verify(eventBus).publish(any(OtpInitiatedEvent.class));
    }

    @Test
    @DisplayName("Start challenge rate limited — throws TooManyRequestsException")
    void startChallenge_rateLimited() {
        when(otpTargetNormalizer.normalize(anyString(), any())).thenReturn("normalized");
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(false);

        assertThatThrownBy(() -> service.startChallenge("+212600000000", OtpChannel.SMS, "LOGIN", Locale.ENGLISH, null))
                .isInstanceOf(TooManyRequestsException.class);

        verify(repository, never()).save(any(), any());
    }

    @Test
    @DisplayName("Start challenge with idempotency key — returns existing challenge ID")
    void startChallenge_idempotent() {
        var target = "+212600000000";
        var idemKey = "idem-123";

        when(otpTargetNormalizer.normalize(target, OtpChannel.SMS)).thenReturn(target);
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        when(idempotencyCache.putIfAbsent(anyString(), anyString(), eq(60))).thenReturn("existing-challenge-id");

        var result = service.startChallenge(target, OtpChannel.SMS, "LOGIN", Locale.ENGLISH, idemKey);

        assertThat(result).isEqualTo("existing-challenge-id");
        verify(repository, never()).save(any(), any());
    }

    @Test
    @DisplayName("Verify success — returns target and channel")
    void verify_success() {
        var challengeId = "challenge-1";
        var code = "123456";
        var target = "+212600000000";
        var challenge = OtpChallenge.builder()
                .id(challengeId)
                .target(target)
                .channel(OtpChannel.SMS)
                .purpose("LOGIN")
                .codeHash("encoded")
                .attempts(0)
                .maxAttempts(5)
                .status(OtpChallengeStatus.PENDING)
                .build();

        when(repository.find(challengeId)).thenReturn(Optional.of(challenge));
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        when(otpEncoder.matches(code, "encoded")).thenReturn(true);
        when(repository.delete(challengeId)).thenReturn(true);
        when(meterRegistry.counter(anyString(), anyString(), anyString())).thenReturn(counter);

        var result = service.verify(challengeId, code);

        assertThat(result.target()).isEqualTo(target);
        assertThat(result.channel()).isEqualTo(OtpChannel.SMS);
        verify(eventBus).publish(any(OtpVerifiedEvent.class));
    }

    @Test
    @DisplayName("Verify invalid code — increments attempts, throws InvalidCodeException")
    void verify_invalidCode() {
        var challengeId = "challenge-1";
        var challenge = OtpChallenge.builder()
                .id(challengeId)
                .target("+212600000000")
                .channel(OtpChannel.SMS)
                .purpose("LOGIN")
                .codeHash("encoded")
                .attempts(0)
                .maxAttempts(5)
                .status(OtpChallengeStatus.PENDING)
                .build();

        when(repository.find(challengeId)).thenReturn(Optional.of(challenge));
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        when(repository.incrementAttempts(eq(challengeId), any())).thenReturn(1);
        when(otpEncoder.matches(anyString(), anyString())).thenReturn(false);
        when(otpConfig.ttl()).thenReturn(Duration.ofMinutes(5));
        when(meterRegistry.counter(anyString(), anyString(), anyString())).thenReturn(counter);

        assertThatThrownBy(() -> service.verify(challengeId, "wrong-code"))
                .isInstanceOf(InvalidCodeException.class);

        verify(eventBus).publish(any(OtpFailedEvent.class));
    }

    @Test
    @DisplayName("Verify max attempts exhausted — throws AttemptsExhaustedException")
    void verify_maxAttemptsExhausted() {
        var challenge = OtpChallenge.builder()
                .id("challenge-1")
                .target("+212600000000")
                .channel(OtpChannel.SMS)
                .purpose("LOGIN")
                .codeHash("encoded")
                .attempts(5)
                .maxAttempts(5)
                .status(OtpChallengeStatus.PENDING)
                .build();

        when(repository.find("challenge-1")).thenReturn(Optional.of(challenge));
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        // Atomic counter returns a value beyond maxAttempts → exhausted.
        when(repository.incrementAttempts(eq("challenge-1"), any())).thenReturn(6);

        assertThatThrownBy(() -> service.verify("challenge-1", "code"))
                .isInstanceOf(AttemptsExhaustedException.class);
    }

    @Test
    @DisplayName("Verify challenge not pending — throws InvalidCodeException")
    void verify_notPending() {
        var challenge = OtpChallenge.builder()
                .id("challenge-1")
                .target("+212600000000")
                .channel(OtpChannel.SMS)
                .codeHash("encoded")
                .attempts(0)
                .maxAttempts(5)
                .status(OtpChallengeStatus.VERIFIED)
                .build();

        when(repository.find("challenge-1")).thenReturn(Optional.of(challenge));
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);

        assertThatThrownBy(() -> service.verify("challenge-1", "code"))
                .isInstanceOf(InvalidCodeException.class);
    }

    @Test
    @DisplayName("Verify challenge not found — throws ChallengeNotFoundException")
    void verify_challengeNotFound() {
        when(repository.find("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verify("unknown", "code"))
                .isInstanceOf(ChallengeNotFoundException.class);
    }

    @Test
    @DisplayName("A repeated request never returns a marker as the challenge id")
    void startChallenge_repeatedWhileFailedOrInProgress() {
        when(otpTargetNormalizer.normalize(anyString(), any())).thenAnswer(call -> call.getArgument(0));
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        when(idempotencyCache.putIfAbsent(anyString(), anyString(), eq(60))).thenReturn("FAILED", "IN_PROGRESS:other");

        assertThatThrownBy(() -> service.startChallenge("+212600000000", OtpChannel.SMS, "LOGIN", Locale.ENGLISH, "key"))
                .isInstanceOf(ma.nobti.shared.domain.exception.MessageNotSentException.class);
        assertThatThrownBy(() -> service.startChallenge("+212600000000", OtpChannel.SMS, "LOGIN", Locale.ENGLISH, "key"))
                .isInstanceOf(IllegalStateException.class);
        verify(repository, never()).save(any(), any());
    }

    @Test
    @DisplayName("The same key for another target is another request")
    void startChallenge_keyBelongsToTheTarget() {
        when(otpTargetNormalizer.normalize(anyString(), any())).thenAnswer(call -> call.getArgument(0));
        when(rateLimiter.tryConsume(anyString(), eq(1L))).thenReturn(true);
        when(rateLimiter.tryConsumeHourly(anyString(), anyLong())).thenReturn(true);
        when(idempotencyCache.putIfAbsent(anyString(), anyString(), eq(60))).thenReturn("challenge");

        service.startChallenge("+212600000000", OtpChannel.SMS, "LOGIN", Locale.ENGLISH, "key");
        service.startChallenge("+212600000001", OtpChannel.SMS, "LOGIN", Locale.ENGLISH, "key");

        var keys = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(idempotencyCache, times(2)).putIfAbsent(keys.capture(), anyString(), eq(60));
        assertThat(keys.getAllValues()).doesNotHaveDuplicates();
    }
}
