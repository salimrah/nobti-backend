package ma.noba.identity.domain.service;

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
        if (totpService.isEnabled(user.getId()) && userRolePort.findRolesByUserId(user.getId()).contains("ADMIN")) {
            return AuthToken.mfaChallenge(tokens.issueMfaToken(user));
        }
        return tokens.issueForUser(user, deviceId);
    }
}
