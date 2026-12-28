package ma.nobti.identity;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import ma.nobti.identity.domain.exception.InvalidTokenException;
import ma.nobti.identity.domain.model.SocialProvider;
import ma.nobti.identity.domain.service.SocialProfile;
import ma.nobti.identity.domain.service.SocialVerifierService;
import ma.nobti.identity.infrastructure.OidcVerifier;
import ma.nobti.identity.infrastructure.config.OidcConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Instant;
import java.util.Date;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OidcVerifierTest {

    private static final String ISSUER = "https://issuer.example";

    private static RSAKey key;
    private static OidcVerifier verifier;

    private final ApplicationContextRunner app = new ApplicationContextRunner()
            .withUserConfiguration(OidcConfig.class, SocialVerifierService.class);

    @BeforeAll
    static void createVerifier() throws Exception {
        key = new RSAKeyGenerator(2048).generate();
        verifier = new OidcVerifier(SocialProvider.GOOGLE, Set.of(ISSUER), Set.of("ios-app", "android-app"),
                new ImmutableJWKSet<>(new JWKSet(key)));
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer(ISSUER).audience("ios-app").subject("sub-1")
                .claim("email", "user@example.com").claim("email_verified", true)
                .expirationTime(Date.from(Instant.now().plusSeconds(600)));
    }

    private static String sign(JWTClaimsSet.Builder claims, RSAKey signingKey) throws Exception {
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }

    private static void assertRejected(String token) {
        assertThatThrownBy(() -> verifier.verify(token)).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void acceptsATokenIssuedToAnyOfOurApps() throws Exception {
        SocialProfile profile = verifier.verify(sign(claims(), key));

        assertThat(profile).isEqualTo(new SocialProfile("sub-1", "user@example.com", null, true));
        assertThat(verifier.verify(sign(claims().audience("android-app"), key)).subject()).isEqualTo("sub-1");
    }

    @Test
    void rejectsForeignAndBrokenTokens() throws Exception {
        assertRejected(sign(claims().audience("another-app"), key));
        assertRejected(sign(claims().audience((String) null), key));
        assertRejected(sign(claims().issuer("https://evil.example"), key));
        assertRejected(sign(claims().expirationTime(Date.from(Instant.now().minusSeconds(600))), key));
        assertRejected(sign(claims().expirationTime(null), key));
        assertRejected(sign(claims().subject(null), key));
        assertRejected(sign(claims(), new RSAKeyGenerator(2048).generate()));
        assertRejected("not.a.token");
        assertRejected(null);
    }

    @Test
    void readsEmailVerifiedAsBooleanOrString() throws Exception {
        assertThat(verifier.verify(sign(claims().claim("email_verified", "true"), key)).emailVerified()).isTrue();
        assertThat(verifier.verify(sign(claims().claim("email_verified", "false"), key)).emailVerified()).isFalse();
        assertThat(verifier.verify(sign(claims().claim("email_verified", null), key)).emailVerified()).isFalse();
    }

    @Test
    void startsWithoutAnyProvider() {
        app.withPropertyValues("oauth.google.client-id=", "oauth.apple.client-id=").run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(OidcVerifier.class);
            var service = context.getBean(SocialVerifierService.class);
            for (SocialProvider provider : SocialProvider.values()) {
                assertThatThrownBy(() -> service.verify(provider, "token"))
                        .isInstanceOf(IllegalArgumentException.class)
                        .hasMessageContaining("Unsupported social provider");
            }
        });
    }

    @Test
    void startsWithConfiguredProviders() {
        app.withPropertyValues("oauth.google.client-id=ios-app, android-app", "oauth.apple.client-id=ma.nobti.app")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(OidcVerifier.class)).hasSize(2);
                    var service = context.getBean(SocialVerifierService.class);
                    assertThatThrownBy(() -> service.verify(SocialProvider.APPLE, null))
                            .isInstanceOf(InvalidTokenException.class);
                    assertThatThrownBy(() -> service.verify(SocialProvider.FACEBOOK, "token"))
                            .isInstanceOf(IllegalArgumentException.class);
                });
    }
}
