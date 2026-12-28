package ma.nobti.app.security;

import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.port.RevokedTokenStore;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.identity.domain.service.UserRolePort;
import ma.nobti.identity.infrastructure.config.JwtTokenProperties;
import ma.nobti.identity.infrastructure.crypto.JwtKeyManager;
import ma.nobti.shared.domain.model.OnboardingStatus;
import ma.nobti.shared.domain.model.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    private static final String ISSUER = "https://api.nobti.ma";

    @Mock UserRolePort userRolePort;
    @Mock RevokedTokenStore revokedTokenStore;
    @Mock UserRepository userRepository;

    private JwtKeyManager keyManager;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        var properties = new JwtTokenProperties();
        properties.jwt.issuer = ISSUER;
        keyManager = new JwtKeyManager(properties);
        filter = new JwtAuthenticationFilter(new AccessTokenAuthenticator(keyManager, userRolePort, revokedTokenStore, userRepository, properties));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private String sign(UUID userId, String subjectOverride, Instant expiration) throws Exception {
        return sign(userId, subjectOverride, expiration, "access", ISSUER);
    }

    private String sign(UUID userId, String subjectOverride, Instant expiration, String type, String issuer)
            throws Exception {
        var claims = new JWTClaimsSet.Builder()
                .subject(subjectOverride != null ? subjectOverride : userId.toString())
                .jwtID(UUID.randomUUID().toString())
                .issuer(issuer)
                .claim("typ", type)
                .issueTime(Date.from(Instant.now().minusSeconds(60)))
                .expirationTime(Date.from(expiration))
                .build();
        var jwt = new SignedJWT(keyManager.currentHeader(), claims);
        jwt.sign(new RSASSASigner(keyManager.currentPrivateKey()));
        return jwt.serialize();
    }

    private void invoke(String token) throws Exception {
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> { });
    }

    @Test
    @DisplayName("Valid token authenticates the user")
    void validTokenAuthenticates() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).status(UserStatus.ACTIVE).onboardingStatus(OnboardingStatus.NEW).build();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRolePort.findRolesByUserId(userId)).thenReturn(Set.of("USER"));

        invoke(sign(userId, null, Instant.now().plusSeconds(300)));

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isInstanceOf(ma.nobti.shared.domain.user.UserPrincipal.class);
        assertThat(((ma.nobti.shared.domain.user.UserPrincipal) auth.getPrincipal()).id()).isEqualTo(userId);
    }

    @Test
    @DisplayName("Tokens of another type, without a type or from another issuer are rejected")
    void onlyOwnAccessTokensAreAccepted() throws Exception {
        UUID userId = UUID.randomUUID();
        Instant expiration = Instant.now().plusSeconds(300);

        for (String token : new String[] {
                sign(userId, null, expiration, "mfa", ISSUER),
                sign(userId, null, expiration, null, ISSUER),
                sign(userId, null, expiration, "access", "https://other.example")}) {
            invoke(token);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        }
        verifyNoInteractions(userRepository);
    }

    @Test
    @DisplayName("Expired token is rejected even though the signature is valid")
    void expiredTokenIsRejected() throws Exception {
        UUID userId = UUID.randomUUID();

        invoke(sign(userId, null, Instant.now().minusSeconds(60)));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("Token with a non-UUID subject does not throw and leaves the request anonymous")
    void malformedSubjectIsIgnored() throws Exception {
        invoke(sign(UUID.randomUUID(), "not-a-uuid", Instant.now().plusSeconds(300)));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
