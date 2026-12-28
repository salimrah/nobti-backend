package ma.nobti.identity.infrastructure;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import ma.nobti.identity.domain.exception.InvalidTokenException;
import ma.nobti.identity.domain.model.SocialProvider;
import ma.nobti.identity.domain.service.SocialProfile;
import ma.nobti.identity.domain.service.SocialProviderVerifier;

import java.util.HashSet;
import java.util.Set;

/** Verifies OpenID Connect ID tokens: signature, issuer, audience and expiry. */
public class OidcVerifier implements SocialProviderVerifier {

    private final SocialProvider provider;
    private final Set<String> issuers;
    private final DefaultJWTProcessor<SecurityContext> processor;

    /** @param clientIds our own client ids; a token issued to any other app is rejected */
    public OidcVerifier(SocialProvider provider, Set<String> issuers, Set<String> clientIds,
                        JWKSource<SecurityContext> keys) {
        if (clientIds.isEmpty()) {
            throw new IllegalArgumentException("No client id configured for " + provider + " login");
        }
        this.provider = provider;
        this.issuers = issuers;
        this.processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, keys));
        processor.setJWTClaimsSetVerifier(
                // A HashSet, because the verifier looks up null, which immutable sets do not allow.
                new DefaultJWTClaimsVerifier<>(new HashSet<>(clientIds), null, Set.of("sub", "iss", "exp"), null));
    }

    @Override
    public SocialProfile verify(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidTokenException("Missing " + provider + " ID token");
        }
        try {
            JWTClaimsSet claims = processor.process(token, null);
            if (!issuers.contains(claims.getIssuer())) {
                throw new InvalidTokenException("Invalid " + provider + " ID token");
            }
            return new SocialProfile(
                    claims.getSubject(),
                    claims.getStringClaim("email"),
                    claims.getStringClaim("name"),
                    // Apple may send this as a string.
                    "true".equals(String.valueOf(claims.getClaim("email_verified"))));
        } catch (InvalidTokenException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidTokenException("Invalid " + provider + " ID token", e);
        }
    }

    @Override
    public boolean supports(SocialProvider provider) {
        return this.provider == provider;
    }
}
