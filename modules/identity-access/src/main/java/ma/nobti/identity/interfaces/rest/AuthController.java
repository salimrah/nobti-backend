package ma.nobti.identity.interfaces.rest;

import ma.nobti.identity.application.dto.ChallengeResponse;
import ma.nobti.identity.application.dto.ChangePasswordRequest;
import ma.nobti.identity.application.dto.ForgotPasswordRequest;
import ma.nobti.identity.application.dto.LinkAccountRequest;
import ma.nobti.identity.application.dto.OtpVerifyRequest;
import ma.nobti.identity.application.dto.PasswordAuthRequest;
import ma.nobti.identity.application.dto.RefreshTokenRequest;
import ma.nobti.identity.application.dto.ResendVerificationRequest;
import ma.nobti.identity.application.dto.ResetPasswordRequest;
import ma.nobti.identity.application.dto.SignupRequest;
import ma.nobti.identity.application.dto.SocialAuthRequest;
import ma.nobti.identity.application.dto.StartOtpRequest;
import ma.nobti.identity.application.dto.VerifyEmailRequest;
import ma.nobti.identity.application.port.TokenPort;
import ma.nobti.identity.application.service.AccountLinkingService;
import ma.nobti.identity.application.service.AuthenticationService;
import ma.nobti.identity.application.service.OtpService;
import ma.nobti.identity.application.service.PasswordChangeService;
import ma.nobti.identity.application.service.PasswordResetService;
import ma.nobti.identity.application.service.SignupService;
import ma.nobti.identity.domain.port.RateLimiterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.exception.TooManyRequestsException;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.domain.model.AuthMethod;
import ma.nobti.identity.domain.model.SocialProvider;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private final OtpService otpService;
    private final AuthenticationService authService;
    private final TokenPort tokenService;
    private final SignupService signupService;
    private final PasswordResetService passwordResetService;
    private final AccountLinkingService accountLinkingService;
    private final RateLimiterService rateLimiter;
    private final PasswordChangeService passwordChangeService;

    private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", Pattern.CASE_INSENSITIVE);

    @PostMapping("/otp/start")
    public ChallengeResponse startOtp(@Valid @RequestBody StartOtpRequest req, @RequestHeader(value = "Idempotency-Key", required = false) String idem, Locale locale) {
        log.info("Starting otp challenge");
        if (idem != null && !UUID_PATTERN.matcher(idem).matches()) {
            throw new IllegalArgumentException("Invalid Idempotency-Key format — must be a UUID");
        }
        String id = otpService.startChallenge(req.target(), req.channel(), req.purpose(), locale, idem);
        return new ChallengeResponse(id);
    }

    @PostMapping("/otp/verify")
    public AuthToken verifyOtp(@Valid @RequestBody OtpVerifyRequest req) {
        return authService.authenticate(AuthMethod.PHONE_OTP, req);
    }

    @PostMapping("/signup")
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest req, Locale locale) {
        // Every request sends an email to the address.
        if (!rateLimiter.tryConsume("rl:signup:" + req.email().trim().toLowerCase(java.util.Locale.ROOT), 1)) {
            throw new TooManyRequestsException("Too many requests. Try again later.");
        }
        var result = signupService.signup(
                new SignupService.SignupData(req.email(), req.password(), req.firstName(), req.lastName()), locale);
        return ResponseEntity.created(URI.create("/auth/session"))
                .body(new SignupResponse(result.userId(), result.email(), result.emailVerified()));
    }

    @PostMapping("/login")
    public AuthToken login(@Valid @RequestBody PasswordAuthRequest req) {
        return authService.authenticate(AuthMethod.PASSWORD, req);
    }

    @PostMapping("/oauth/verify")
    public AuthToken oauthVerify(@Valid @RequestBody SocialAuthRequest req) {
        return authService.authenticate(AuthMethod.SOCIAL, req);
    }

    @PostMapping("/token/refresh")
    public AuthToken refresh(@Valid @RequestBody RefreshTokenRequest req) {
        // Key by the token's SHA-256 hash (not String.hashCode), so distinct tokens cannot collide
        // into the same rate-limit bucket.
        if (!rateLimiter.tryConsume(
                "rl:token:refresh:" + org.apache.commons.codec.digest.DigestUtils.sha256Hex(req.refreshToken()), 1)) {
            throw new TooManyRequestsException("Too many requests. Try again later.");
        }
        return tokenService.refresh(req.refreshToken());
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest req, Locale locale) {
        if (!rateLimiter.tryConsume("rl:forgot:pw:" + req.email().toLowerCase(java.util.Locale.ROOT), 1)) {
            throw new TooManyRequestsException("Too many requests. Try again later.");
        }
        passwordResetService.requestReset(req.email(), locale);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        passwordResetService.resetPassword(req.token(), req.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Void> verifyEmail(@Valid @RequestBody VerifyEmailRequest req) {
        signupService.verifyEmail(req.email(), req.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Void> resendVerification(@Valid @RequestBody ResendVerificationRequest req, Locale locale) {
        if (!rateLimiter.tryConsume("rl:resend:verify:" + req.email().toLowerCase(java.util.Locale.ROOT), 1)) {
            throw new TooManyRequestsException("Too many requests. Try again later.");
        }
        signupService.resendVerification(req.email(), locale);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestBody(required = false) LogoutRequest req,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        // Revoke the bearer access token presented in the Authorization header, if any.
        if (authorization != null && authorization.startsWith("Bearer ")) {
            tokenService.revoke(authorization.substring(7));
        }
        if (req != null) {
            if (req.accessToken() != null) {
                tokenService.revoke(req.accessToken());
            }
            if (req.refreshToken() != null) {
                var hash = org.apache.commons.codec.digest.DigestUtils.sha256Hex(req.refreshToken());
                tokenService.revokeRefreshToken(hash);
            }
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/session")
    public ResponseEntity<Void> logoutCurrent(@RequestHeader("Authorization") String authorization) {
        tokenService.revoke(authorization.substring("Bearer ".length()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/accounts/linked")
    public ResponseEntity<List<String>> getLinkedAccounts(@AuthenticationPrincipal UserPrincipal user) {
        UUID userId = user.id();
        return ResponseEntity.ok(accountLinkingService.getLinkedProviders(userId));
    }

    @PostMapping("/accounts/link")
    public ResponseEntity<List<String>> linkAccount(@AuthenticationPrincipal UserPrincipal user,
                                                     @Valid @RequestBody LinkAccountRequest req) {
        UUID userId = user.id();
        var providers = accountLinkingService.linkAccount(userId, req.provider(), req.idToken(), req.accessToken());
        return ResponseEntity.ok(providers);
    }

    @PostMapping("/accounts/unlink")
    public ResponseEntity<List<String>> unlinkAccount(@AuthenticationPrincipal UserPrincipal user,
                                                       @Valid @RequestBody UnlinkAccountRequest req) {
        UUID userId = user.id();
        var providers = accountLinkingService.unlinkAccount(userId, req.provider());
        return ResponseEntity.ok(providers);
    }

    @GetMapping("/hello")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("noba-backend is running");
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal UserPrincipal user,
                                               @Valid @RequestBody ChangePasswordRequest request) {
        UUID userId = user.id();
        passwordChangeService.change(userId, user.email(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    // Item 6: List active sessions
    @GetMapping("/sessions")
    public ResponseEntity<List<ma.nobti.identity.application.dto.ActiveSessionView>> listSessions(
            @AuthenticationPrincipal UserPrincipal user) {
        UUID userId = user.id();
        return ResponseEntity.ok(tokenService.getActiveSessions(userId));
    }

    // Item 7: Revoke all sessions (logout all devices)
    @PostMapping("/sessions/revoke-all")
    public ResponseEntity<Void> revokeAllSessions(
            @AuthenticationPrincipal UserPrincipal user) {
        UUID userId = user.id();
        tokenService.revokeAllUserTokens(userId);
        return ResponseEntity.noContent().build();
    }

    // Item 5: Revoke a specific session
    @DeleteMapping("/sessions/{tokenId}")
    public ResponseEntity<Void> revokeSession(
            @PathVariable UUID tokenId,
            @AuthenticationPrincipal UserPrincipal user) {
        UUID userId = user.id();
        boolean revoked = tokenService.revokeSession(tokenId, userId);
        return revoked ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    public record SignupResponse(UUID userId, String email, boolean emailVerified) {}
    public record LogoutRequest(String accessToken, String refreshToken) {}
    public record UnlinkAccountRequest(SocialProvider provider) {}
}
