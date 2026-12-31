package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.HashService;
import ma.nobti.identity.domain.port.LoginAttemptLimiter;
import ma.nobti.identity.domain.port.PasswordHasher;
import ma.nobti.identity.domain.port.CallerPort;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.domain.model.*;
import ma.nobti.identity.application.dto.PasswordAuthRequest;
import ma.nobti.identity.domain.port.CredentialPasswordRepository;
import ma.nobti.identity.domain.port.UserRepository;
import ma.nobti.identity.domain.event.UserAuthenticatedEvent;
import org.springframework.stereotype.Service;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.event.EventBus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class PasswordAuthenticator implements Authenticator<PasswordAuthRequest, AuthToken> {
    private final UserRepository users;
    private final CredentialPasswordRepository credentialPasswords;
    private final PasswordHasher hasher;
    private final LoginCompletionService loginCompletion;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final AuditService auditService;
    private final EventBus eventBus;
    private final HashService hashService;
    private final CallerPort callerPort;

    /** For one account, from all addresses together. High, so that others cannot easily lock out its owner. */
    private static final int MAX_FAILURES_PER_ACCOUNT = 50;

    /** Checked when there is no password, so that the answer takes as long as for an existing account. */
    private volatile String unusedHash;

    @Override
    public boolean supports(AuthMethod method) {
        return method == AuthMethod.PASSWORD;
    }

    @Override @Transactional
    public AuthToken authenticate(PasswordAuthRequest req) {
        String emailNorm = req.email().trim().toLowerCase(Locale.ROOT);
        String emailHash = hashService.hash(emailNorm);

        String address = callerPort.address();
        String caller = emailNorm + "|" + (address != null ? address : "unknown");
        if (!loginAttemptLimiter.isAllowed(caller)
                || !loginAttemptLimiter.isAllowed(emailNorm, MAX_FAILURES_PER_ACCOUNT)) {
            throw new ValidationException(ErrorCode.AUTH_ACCOUNT_LOCKED, "Account is temporarily locked due to too many failed attempts");
        }

        User user = users.findByEmailHash(emailHash).orElse(null);
        String passwordHash = user == null ? null : credentialPasswords.findByUserId(user.getId())
                .map(CredentialPassword::getPasswordHash).orElse(null);
        boolean matches = hasher.matches(req.password(), passwordHash != null ? passwordHash : unusedHash());
        if (passwordHash == null || !matches) {
            loginAttemptLimiter.recordFailure(caller);
            loginAttemptLimiter.recordFailure(emailNorm);
            throw new ValidationException(ErrorCode.AUTH_INVALID_CREDENTIALS, "Invalid email or password");
        }

        loginAttemptLimiter.reset(caller);
        loginAttemptLimiter.reset(emailNorm);
        auditService.record(user.getId(), "LOGIN", null, null);
        eventBus.publish(new UserAuthenticatedEvent(user.getId().toString(), "email_password"));

        // Also refuses pending and suspended accounts, but only to someone who knows the password.
        return loginCompletion.complete(user, req.deviceId());
    }

    private String unusedHash() {
        if (unusedHash == null) {
            unusedHash = hasher.hash("no account has this password");
        }
        return unusedHash;
    }
}
