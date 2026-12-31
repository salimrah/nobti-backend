package ma.nobti.identity.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.application.port.TokenPort;
import ma.nobti.identity.domain.exception.TooManyRequestsException;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.port.LoginAttemptLimiter;
import ma.nobti.identity.domain.port.RateLimiterService;
import ma.nobti.identity.domain.port.UserRepository;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * TOTP enrolment and the second login step. Not transactional: a wrong code throws, and its audit
 * entry must stay.
 */
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    private static final Logger log = LoggerFactory.getLogger(TwoFactorService.class);

    private final TotpService totp;
    private final TokenPort tokens;
    private final UserRepository users;
    private final AuditService auditService;
    private final RateLimiterService rateLimiter;
    private final LoginAttemptLimiter attempts;

    public boolean isEnabled(UUID userId) {
        return totp.isEnabled(userId);
    }

    public TotpService.Setup startSetup(UUID userId, String accountLabel) {
        return totp.startSetup(userId, accountLabel);
    }

    public void enable(UUID userId, String code) {
        totp.enable(userId, code);
        auditService.record(userId, "MFA_ENABLED", null, null);
    }

    public void disable(UUID userId, String code) {
        checkAttemptAllowed(userId);
        try {
            totp.disable(userId, code);
        } catch (IllegalArgumentException e) {
            attempts.recordFailure(attemptKey(userId));
            throw e;
        }
        attempts.reset(attemptKey(userId));
        auditService.record(userId, "MFA_DISABLED", null, null);
    }

    /** Exchanges a short-lived MFA token and a TOTP code for real tokens. */
    public AuthToken verify(String mfaToken, String code) {
        UUID userId = tokens.verifyMfaToken(mfaToken)
                .orElseThrow(() -> new ValidationException(ErrorCode.AUTH_INVALID_CREDENTIALS,
                        "Invalid or expired verification token"));
        checkAttemptAllowed(userId);
        if (!totp.verify(userId, code)) {
            attempts.recordFailure(attemptKey(userId));
            auditService.record(userId, "MFA_FAILED", null, null);
            throw new ValidationException(ErrorCode.AUTH_INVALID_CREDENTIALS, "Invalid verification code");
        }
        attempts.reset(attemptKey(userId));
        User user = users.findById(userId)
                .orElseThrow(() -> new ValidationException(ErrorCode.AUTH_INVALID_CREDENTIALS, "Invalid account"));
        auditService.record(userId, "MFA_VERIFIED", null, null);
        log.info("TOTP second factor verified for user {}", userId);
        return tokens.issueForUser(user, null);
    }

    /**
     * Stops code guessing against one account, whatever addresses the guesses come from. The rate limit
     * counts atomically, so parallel requests cannot slip past the lockout.
     */
    private void checkAttemptAllowed(UUID userId) {
        if (!attempts.isAllowed(attemptKey(userId))) {
            throw new ValidationException(ErrorCode.AUTH_ACCOUNT_LOCKED,
                    "Too many wrong codes. Try again in 15 minutes.");
        }
        if (!rateLimiter.tryConsume("rl:mfa:" + userId, 1)) {
            throw new TooManyRequestsException("Too many attempts. Try again in a minute.");
        }
    }

    private static String attemptKey(UUID userId) {
        return "mfa:" + userId;
    }
}
