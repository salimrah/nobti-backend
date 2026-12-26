package ma.noba.regression;

import ma.noba.identity.domain.model.VerificationChallenge;
import ma.noba.identity.domain.repository.VerificationChallengeRepository;
import ma.noba.identity.domain.service.HashService;
import ma.noba.identity.domain.service.UserRolePort;
import ma.noba.identity.infrastructure.TokenService;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AuthRegressionTest extends RegressionTestSupport {

    @Autowired TokenService tokens;
    @Autowired VerificationChallengeRepository challenges;
    @Autowired HashService hashService;
    @Autowired UserRolePort userRoles;

    @Test
    void mfaTokenIsNotAnAccessToken() {
        TestUser user = newUser();
        String mfaToken = tokens.issueMfaToken(userRepository.findById(user.id()).orElseThrow());

        assertThat(profileStatus(mfaToken)).isEqualTo(401);
    }

    @Test
    void adminWithTotpNeedsACodeToLogIn() {
        TestUser admin = newAdmin();
        String secret = enableTotp(admin);

        Response login = created(tryLogin(admin.email(), PASSWORD));
        assertThat(login.json().get("mfaRequired").asBoolean()).isTrue();
        assertThat(login.json().path("accessToken").asText(null)).isNull();
        assertThat(login.json().path("refreshToken").asText(null)).isNull();

        // The next step, because the code of the current one was used to enable TOTP.
        Response verified = created(verifyTotp(login.text("mfaToken"), totpCode(secret, 1)));
        assertThat(profileStatus(verified.text("accessToken"))).isEqualTo(200);
    }

    @Test
    void wrongTotpCodesLockTheSecondFactor() {
        TestUser admin = newAdmin();
        String secret = enableTotp(admin);
        String mfaToken = created(tryLogin(admin.email(), PASSWORD)).text("mfaToken");

        for (int i = 0; i < 5; i++) {
            assertThat(verifyTotp(mfaToken, "not-a-code").isSuccess()).isFalse();
        }

        Response locked = verifyTotp(mfaToken, totpCode(secret, 1));
        assertThat(locked.isSuccess()).as("correct code after 5 wrong ones").isFalse();
        assertThat(locked.text("message")).contains("15 minutes");
        assertThat(call("POST", "/api/v1/auth/2fa/disable", admin.token(), Map.of("code", totpCode(secret, 1)))
                .isSuccess()).as("disabling TOTP while locked").isFalse();
    }

    private TestUser newAdmin() {
        TestUser user = newUser();
        userRoles.assignRole(user.id(), "ADMIN");
        return user;
    }

    private String enableTotp(TestUser user) {
        String secret = created(call("POST", "/api/v1/auth/2fa/setup", user.token(), null)).text("secret");
        created(call("POST", "/api/v1/auth/2fa/enable", user.token(), Map.of("code", totpCode(secret, 0))));
        return secret;
    }

    private Response verifyTotp(String mfaToken, String code) {
        return call("POST", "/api/v1/auth/2fa/verify", null, Map.of("mfaToken", mfaToken, "code", code));
    }

    private static String totpCode(String secret, int stepOffset) {
        try {
            var bits = new StringBuilder();
            for (char c : secret.toCharArray()) {
                int value = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c);
                bits.append(String.format("%5s", Integer.toBinaryString(value)).replace(' ', '0'));
            }
            byte[] key = new byte[bits.length() / 8];
            for (int i = 0; i < key.length; i++) {
                key[i] = (byte) Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2);
            }
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            long step = Instant.now().getEpochSecond() / 30 + stepOffset;
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int binary = ByteBuffer.wrap(hash, hash[hash.length - 1] & 0x0F, 4).getInt() & 0x7FFFFFFF;
            return String.format("%06d", binary % 1_000_000);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void facebookLoginIsOff() {
        Response login = call("POST", "/api/v1/auth/oauth/verify", null,
                Map.of("provider", "facebook", "idToken", "any", "accessToken", "any"));

        assertThat(login.status()).isEqualTo(400);
        assertThat(login.body()).contains("Unsupported social provider");
    }

    @Test
    void publicKeysAreServed() {
        Response jwks = call("GET", "/.well-known/jwks.json", null, null);

        assertThat(jwks.status()).isEqualTo(200);
        assertThat(jwks.json().get("keys")).isNotEmpty()
                .allSatisfy(key -> assertThat(key.has("d")).as("private key part").isFalse());
    }

    @Test
    @Disabled("Enabled in PR 1.7 — P0-04")
    void verificationCodesAreNotLogged(CapturedOutput output) {
        newUser();

        assertThat(output.getAll()).doesNotContain("Your verification code is");
    }

    @Test
    void reusingARefreshTokenRevokesTheWholeFamily() {
        TestUser user = newUser();
        String rotated = created(refresh(user.refreshToken())).text("refreshToken");

        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
        assertThat(refresh(rotated).isSuccess()).as("rotated token after reuse was detected").isFalse();
    }

    @Test
    void onlyOneParallelRefreshWins() {
        TestUser user = newUser();

        var results = inParallel(10, i -> refresh(user.refreshToken()));

        assertThat(results).filteredOn(Response::isSuccess).hasSize(1);
    }

    @Test
    void activeSessionsCanBeListed() {
        Response sessions = call("GET", "/api/v1/auth/sessions", newUser().token(), null);

        assertThat(sessions.status()).isEqualTo(200);
        assertThat(sessions.json()).isNotEmpty();
    }

    @Test
    void endingTheSessionRevokesTheAccessToken() {
        TestUser user = newUser();

        assertThat(call("DELETE", "/api/v1/auth/session", user.token(), null).status()).isEqualTo(204);
        assertThat(profileStatus(user.token())).isEqualTo(401);
    }

    @Test
    void changingThePasswordRevokesOtherSessions() {
        TestUser user = newUser();

        Response change = call("PUT", "/api/v1/auth/password", user.token(),
                Map.of("currentPassword", PASSWORD, "newPassword", "OtherPass123!"));

        assertThat(change.status()).isEqualTo(204);
        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
    }

    @Test
    void resettingThePasswordRevokesExistingSessions() {
        TestUser user = newUser();
        String token = plantChallenge(user, "password_reset");

        created(call("POST", "/api/v1/auth/reset-password", null,
                Map.of("token", token, "newPassword", "OtherPass123!")));

        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
    }

    @Test
    void sessionsCanBeEndedOneByOne() {
        TestUser phone = newUser();
        TestUser laptop = login(phone.id(), phone.email());
        String phoneSession = jdbc.queryForObject("select id from refresh_tokens where token_hash = ?",
                String.class, org.apache.commons.codec.digest.DigestUtils.sha256Hex(phone.refreshToken()));

        assertThat(call("DELETE", "/api/v1/auth/sessions/" + phoneSession, laptop.token(), null).status())
                .isEqualTo(204);

        assertThat(profileStatus(phone.token())).as("access token of the ended session").isEqualTo(401);
        assertThat(refresh(phone.refreshToken()).isSuccess()).isFalse();
        assertThat(profileStatus(laptop.token())).as("other session").isEqualTo(200);
        assertThat(refresh(laptop.refreshToken()).isSuccess()).isTrue();
    }

    @Test
    void loggingOutEndsTheSessionEvenAfterARefresh() {
        TestUser user = newUser();
        Response rotated = created(refresh(user.refreshToken()));

        created(call("POST", "/api/v1/auth/logout", null, Map.of("refreshToken", rotated.text("refreshToken"))));

        assertThat(profileStatus(user.token())).as("access token from before the refresh").isEqualTo(401);
        assertThat(profileStatus(rotated.text("accessToken"))).isEqualTo(401);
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
