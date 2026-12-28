package ma.nobti.identity.infrastructure.config;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import ma.nobti.identity.domain.model.SocialProvider;
import ma.nobti.identity.infrastructure.OidcVerifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.MalformedURLException;
import java.net.URI;
import java.util.Set;

/**
 * Social login providers. Each is active only when its client id is set. A client id property may list
 * several ids, separated by commas: the iOS, Android and web apps each have their own.
 */
@Configuration
public class OidcConfig {

    private static final int TIMEOUT_MS = 3_000;
    private static final int MAX_BYTES = 100_000;

    @Bean
    @ConditionalOnExpression("'${oauth.google.client-id:}'.trim() != ''")
    OidcVerifier googleVerifier(@Value("${oauth.google.client-id}") Set<String> clientIds) throws MalformedURLException {
        return new OidcVerifier(SocialProvider.GOOGLE,
                Set.of("https://accounts.google.com", "accounts.google.com"),
                clientIds, keysAt("https://www.googleapis.com/oauth2/v3/certs"));
    }

    @Bean
    @ConditionalOnExpression("'${oauth.apple.client-id:}'.trim() != ''")
    OidcVerifier appleVerifier(@Value("${oauth.apple.client-id}") Set<String> clientIds) throws MalformedURLException {
        return new OidcVerifier(SocialProvider.APPLE,
                Set.of("https://appleid.apple.com"),
                clientIds, keysAt("https://appleid.apple.com/auth/keys"));
    }

    /** Downloads the provider's keys on first use and caches them. */
    private static JWKSource<SecurityContext> keysAt(String url) throws MalformedURLException {
        return JWKSourceBuilder.<SecurityContext>create(URI.create(url).toURL(),
                new DefaultResourceRetriever(TIMEOUT_MS, TIMEOUT_MS, MAX_BYTES)).retrying(true).build();
    }
}
