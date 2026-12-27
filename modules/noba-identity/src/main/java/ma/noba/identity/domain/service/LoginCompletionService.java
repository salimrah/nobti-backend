package ma.noba.identity.domain.service;

import ma.noba.shared.domain.exception.ValidationException;
import ma.noba.shared.domain.exception.ErrorCode;
import ma.noba.shared.domain.model.UserStatus;
import lombok.RequiredArgsConstructor;
import ma.noba.identity.application.AuthToken;
import ma.noba.identity.domain.model.User;
import ma.noba.shared.DomainService;

import java.util.UUID;

/**
 * Last step of every login method, once the first factor is proven. Authenticators must use this
 * instead of issuing tokens themselves, so that none of them can skip the second factor.
 */
@DomainService
@RequiredArgsConstructor
public class LoginCompletionService {

    private final TokenPort tokens;
    private final TotpService totpService;
    private final UserRolePort userRolePort;

    /** Issues tokens, or an MFA challenge for administrators with TOTP enabled. */
    public AuthToken complete(User user, UUID deviceId) {
        if (user.getStatus() == UserStatus.PENDING) {
            throw new ValidationException(ErrorCode.EMAIL_NOT_VERIFIED, "Email is not verified");
        }
        if (!user.isActive()) {
            throw new ValidationException(ErrorCode.USER_SUSPENDED, "This account is not active");
        }
        if (totpService.isEnabled(user.getId()) && userRolePort.findRolesByUserId(user.getId()).contains("ADMIN")) {
            return AuthToken.mfaChallenge(tokens.issueMfaToken(user));
        }
        return tokens.issueForUser(user, deviceId);
    }
}
