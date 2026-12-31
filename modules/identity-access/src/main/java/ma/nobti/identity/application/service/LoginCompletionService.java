package ma.nobti.identity.application.service;

import ma.nobti.identity.application.port.TokenPort;
import ma.nobti.identity.domain.port.UserRolePort;
import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.model.UserStatus;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.domain.model.User;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Last step of every login method, once the first factor is proven. Authenticators must use this
 * instead of issuing tokens themselves, so that none of them can skip the second factor.
 */
@Service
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
