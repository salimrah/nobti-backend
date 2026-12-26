package ma.noba.regression;

import ma.noba.identity.domain.model.VerificationChallenge;
import ma.noba.identity.domain.repository.VerificationChallengeRepository;
import ma.noba.identity.domain.service.HashService;
import ma.noba.identity.infrastructure.FacebookVerifier;
import ma.noba.identity.infrastructure.TokenService;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AuthRegressionTest extends RegressionTestSupport {

    @Autowired TokenService tokens;
    @Autowired ApplicationContext context;
    @Autowired VerificationChallengeRepository challenges;
    @Autowired HashService hashService;

    @Test
    @Disabled("Enabled in PR 1.4 — P0-01")
    void mfaTokenIsNotAnAccessToken() {
        TestUser user = newUser();
        String mfaToken = tokens.issueMfaToken(userRepository.findById(user.id()).orElseThrow());

        assertThat(profileStatus(mfaToken)).isEqualTo(401);
    }

    @Test
    @Disabled("Enabled in PR 1.6 — P0-02")
    void facebookLoginIsOffWhenNotConfigured() {
        assertThat(context.getBeanNamesForType(FacebookVerifier.class)).isEmpty();
    }

    @Test
    @Disabled("Enabled in PR 1.6 — P1-16")
    void publicKeysAreServed() {
        Response jwks = call("GET", "/.well-known/jwks.json", null, null);

        assertThat(jwks.status()).isEqualTo(200);
        assertThat(jwks.json().get("keys")).isNotEmpty();
    }

    @Test
    @Disabled("Enabled in PR 1.7 — P0-04")
    void verificationCodesAreNotLogged(CapturedOutput output) {
        newUser();

        assertThat(output.getAll()).doesNotContain("Your verification code is");
    }

    @Test
    @Disabled("Enabled in PR 1.5 — P0-07")
    void reusingARefreshTokenRevokesTheWholeFamily() {
        TestUser user = newUser();
        String rotated = created(refresh(user.refreshToken())).text("refreshToken");

        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
        assertThat(refresh(rotated).isSuccess()).as("rotated token after reuse was detected").isFalse();
    }

    @Test
    @Disabled("Enabled in PR 1.5 — P0-07")
    void onlyOneParallelRefreshWins() {
        TestUser user = newUser();

        var results = inParallel(10, i -> refresh(user.refreshToken()));

        assertThat(results).filteredOn(Response::isSuccess).hasSize(1);
    }

    @Test
    @Disabled("Enabled in PR 1.5 — P0-07")
    void activeSessionsCanBeListed() {
        Response sessions = call("GET", "/api/v1/auth/sessions", newUser().token(), null);

        assertThat(sessions.status()).isEqualTo(200);
        assertThat(sessions.json()).isNotEmpty();
    }

    @Test
    @Disabled("Enabled in PR 1.5 — P0-07")
    void endingTheSessionRevokesTheAccessToken() {
        TestUser user = newUser();

        assertThat(call("DELETE", "/api/v1/auth/session", user.token(), null).status()).isEqualTo(204);
        assertThat(profileStatus(user.token())).isEqualTo(401);
    }

    @Test
    @Disabled("Enabled in PR 1.5 — P0-07")
    void changingThePasswordRevokesOtherSessions() {
        TestUser user = newUser();

        Response change = call("PUT", "/api/v1/auth/password", user.token(),
                Map.of("currentPassword", PASSWORD, "newPassword", "OtherPass123!"));

        assertThat(change.status()).isEqualTo(204);
        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
    }

    @Test
    @Disabled("Enabled in PR 1.5 — P0-07")
    void resettingThePasswordRevokesExistingSessions() {
        TestUser user = newUser();
        String token = plantChallenge(user, "password_reset");

        created(call("POST", "/api/v1/auth/reset-password", null,
                Map.of("token", token, "newPassword", "OtherPass123!")));

        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
    }

    @Test
    @Disabled("Enabled in PR 2.5 — P1-10")
    void suspendedUserCannotReactivateByVerifyingEmail() {
        TestUser user = newUser();
        jdbc.update("update users set status = 'DISABLED' where id = ?", user.id());
        String code = plantChallenge(user, "email_verify");

        call("POST", "/api/v1/auth/verify-email", null, Map.of("email", user.email(), "code", code));

        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, user.id()))
                .isEqualTo("DISABLED");
    }

    /** Stores a challenge with a known code, because the real code is only sent to the user. */
    private String plantChallenge(TestUser user, String type) {
        String code = "code-" + UUID.randomUUID();
        challenges.save(VerificationChallenge.builder()
                .user(userRepository.findById(user.id()).orElseThrow())
                .challengeType(type)
                .codeHash(hashService.hash(code))
                .maxAttempts(5)
                .expiresAt(Instant.now().plusSeconds(600))
                .build());
        return code;
    }

    @Test
    @Disabled("Enabled in PR 3.4 — P1-24")
    void metricsAreNotVisibleToOrdinaryUsers() {
        assertThat(call("GET", "/actuator/metrics", newUser().token(), null).status()).isIn(401, 403, 404);
    }
}
