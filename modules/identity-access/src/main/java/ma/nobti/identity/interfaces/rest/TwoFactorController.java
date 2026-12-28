package ma.nobti.identity.interfaces.rest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.AuthToken;
import ma.nobti.identity.domain.exception.TooManyRequestsException;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.identity.domain.service.AuditService;
import ma.nobti.identity.domain.service.LoginAttemptLimiter;
import ma.nobti.identity.domain.service.RateLimiterService;
import ma.nobti.identity.domain.service.TokenPort;
import ma.nobti.identity.domain.service.TotpService;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** TOTP enrolment and the second login step. */
@RestController
@RequestMapping("/api/v1/auth/2fa")
@RequiredArgsConstructor
public class TwoFactorController {

    private static final Logger log = LoggerFactory.getLogger(TwoFactorController.class);

    private final TotpService totp;
    private final TokenPort tokens;
    private final UserRepository users;
    private final AuditService auditService;
    private final RateLimiterService rateLimiter;
    private final LoginAttemptLimiter attempts;

    public record CodeRequest(@NotBlank String code) {
    }

    public record VerifyRequest(@NotBlank String mfaToken, @NotBlank String code) {
    }

    public record SetupResponse(String secret, String otpauthUri) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Boolean>> status(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(Map.of("enabled", totp.isEnabled(user.id())));
    }

    @PostMapping("/setup")
    public ResponseEntity<SetupResponse> setup(@AuthenticationPrincipal UserPrincipal user) {
        String label = user.email() != null ? user.email() : user.phone();
        TotpService.Setup setup = totp.startSetup(user.id(), label);
        return ResponseEntity.ok(new SetupResponse(setup.secret(), setup.otpauthUri()));
    }

    @PostMapping("/enable")
    public ResponseEntity<Map<String, Boolean>> enable(@AuthenticationPrincipal UserPrincipal user,
                                                       @Valid @RequestBody CodeRequest request) {
        totp.enable(user.id(), request.code());
        auditService.record(user.id(), "MFA_ENABLED", null, null);
        return ResponseEntity.ok(Map.of("enabled", true));
    }

    @PostMapping("/disable")
    public ResponseEntity<Map<String, Boolean>> disable(@AuthenticationPrincipal UserPrincipal user,
                                                        @Valid @RequestBody CodeRequest request) {
        checkAttemptAllowed(user.id());
        try {
            totp.disable(user.id(), request.code());
        } catch (IllegalArgumentException e) {
            attempts.recordFailure(attemptKey(user.id()));
            throw e;
        }
        attempts.reset(attemptKey(user.id()));
        auditService.record(user.id(), "MFA_DISABLED", null, null);
        return ResponseEntity.ok(Map.of("enabled", false));
    }

    /** Second step of login: exchanges a short-lived MFA token + TOTP code for real tokens. */
    @PostMapping("/verify")
    public AuthToken verify(@Valid @RequestBody VerifyRequest request) {
        UUID userId = tokens.verifyMfaToken(request.mfaToken())
                .orElseThrow(() -> new ValidationException(ErrorCode.AUTH_INVALID_CREDENTIALS,
                        "Invalid or expired verification token"));
        checkAttemptAllowed(userId);
        if (!totp.verify(userId, request.code())) {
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
