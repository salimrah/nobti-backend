package ma.nobti.app.security;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.SignedTokenType;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.port.RevokedTokenStore;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.identity.domain.service.UserRolePort;
import ma.nobti.identity.infrastructure.config.JwtTokenProperties;
import ma.nobti.identity.infrastructure.crypto.JwtKeyManager;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.crypto.RSASSAVerifier;

import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Checks an access token. Used for HTTP requests and WebSocket connections. */
@Component
@RequiredArgsConstructor
public class AccessTokenAuthenticator {

    private static final Logger log = LoggerFactory.getLogger(AccessTokenAuthenticator.class);
    private static final String BEARER = "Bearer ";

    private final JwtKeyManager keyManager;
    private final UserRolePort userRolePort;
    private final RevokedTokenStore revokedTokenStore;
    private final UserRepository userRepository;
    private final JwtTokenProperties properties;

    /** @return the signed-in user, or empty if the header holds no valid access token */
    public Optional<UserPrincipal> authenticate(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER)) {
            return Optional.empty();
        }
        try {
            SignedJWT jwt = SignedJWT.parse(authorizationHeader.substring(BEARER.length()));
            if (!isSignedByUs(jwt)) {
                return Optional.empty();
            }
            var claims = jwt.getJWTClaimsSet();

            // Other tokens, such as the MFA token, are signed with the same key but are not a login.
            if (!SignedTokenType.ACCESS.value().equals(claims.getStringClaim(SignedTokenType.CLAIM))
                    || !Objects.equals(claims.getIssuer(), properties.jwt.issuer)) {
                return Optional.empty();
            }

            // Signature verification alone does not validate `exp`.
            Date expiration = claims.getExpirationTime();
            if (expiration == null || expiration.toInstant().isBefore(Instant.now()) || claims.getSubject() == null) {
                return Optional.empty();
            }

            String jti = claims.getJWTID();
            String session = claims.getStringClaim(SignedTokenType.SESSION_CLAIM);
            if (jti != null && revokedTokenStore.isRevoked(jti)
                    || session != null && revokedTokenStore.isRevoked(session)) {
                return Optional.empty();
            }

            UUID userId = UUID.fromString(claims.getSubject());
            if (userRepository.findById(userId).filter(User::isActive).isEmpty()) {
                log.warn("Rejecting token for inactive or nonexistent user: {}", userId);
                return Optional.empty();
            }
            return Optional.of(new UserPrincipal(userId, null, null, userRolePort.findRolesByUserId(userId)));
        } catch (ParseException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private boolean isSignedByUs(SignedJWT jwt) {
        return keyManager.allPublicKeys().stream().anyMatch(publicKey -> {
            try {
                return jwt.verify(new RSASSAVerifier(publicKey));
            } catch (JOSEException e) {
                return false;
            }
        });
    }
}
