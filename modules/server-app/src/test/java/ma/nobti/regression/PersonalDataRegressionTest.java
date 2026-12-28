package ma.nobti.regression;

import com.fasterxml.jackson.databind.JsonNode;
import ma.nobti.identity.infrastructure.crypto.StoredDataUpgrade;
import ma.nobti.shared.domain.crypto.AesGcmCrypto;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PersonalDataRegressionTest extends RegressionTestSupport {

    @Autowired StoredDataUpgrade upgrade;

    @Test
    void signingUpDoesNotRevealWhoHasAnAccount() {
        String taken = newUser().email();
        String unused = "unused-" + UUID.randomUUID() + "@example.com";

        Response forTaken = signUp(taken);
        Response forNew = signUp(unused);

        assertThat(forTaken.status()).isEqualTo(forNew.status());
        assertThat(forTaken.body().replace(forTaken.text("userId"), "").replace(taken, ""))
                .isEqualTo(forNew.body().replace(forNew.text("userId"), "").replace(unused, ""));
        assertThat(tryLogin(taken, PASSWORD).isSuccess()).isTrue();
    }

    @Test
    void verificationDoesNotRevealWhoHasAnAccount() {
        String email = newUser().email();
        String unknown = "unknown-" + UUID.randomUUID() + "@example.com";

        assertThat(verify(unknown).status()).isEqualTo(verify(email).status());
        assertThat(message(verify(unknown))).isEqualTo(message(verify(email)));
        assertThat(resend(unknown).status()).isEqualTo(resend(email).status());
    }

    @Test
    void wrongPasswordsLockOutTheirSenderAndNotTheOwner() {
        TestUser user = newUser();
        for (int i = 0; i < 5; i++) {
            assertThat(loginFrom("198.51.100.7", user.email(), "Wrong-" + i).isSuccess()).isFalse();
        }

        assertThat(loginFrom("198.51.100.7", user.email(), PASSWORD).isSuccess()).isFalse();
        assertThat(loginFrom("198.51.100.8", user.email(), PASSWORD).isSuccess()).isTrue();
    }

    @Test
    void onlyTenCodesPerHourAreSentToOneNumber() {
        String phone = "+2126" + (10_000_000 + (int) (Math.random() * 89_999_999));
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            // As if a minute had passed, so that only the hourly limit counts.
            redisTemplate.delete("rate_limit:rl:otp:send:SMS:" + phone);
            statuses.add(call("POST", "/api/v1/auth/otp/start", null,
                    "{\"target\":\"" + phone + "\",\"channel\":\"SMS\",\"purpose\":\"LOGIN\"}",
                    "Content-Type", "application/json", "X-Forwarded-For", "198.51.100." + (20 + i)).status());
        }

        assertThat(statuses.subList(0, 10)).containsOnly(200);
        assertThat(statuses.get(10)).isEqualTo(429);
    }

    @Autowired org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

    @Test
    void aSharedPhoneOnlyGetsMessagesForItsCurrentUser() {
        TestUser before = newUser();
        TestUser now = newUser();
        String phone = "fcm-" + UUID.randomUUID();
        for (TestUser user : List.of(before, now)) {
            created(call("POST", "/api/v1/users/me/device", user.token(), Map.of("fcmToken", phone, "platform", "ANDROID")));
        }

        assertThat(jdbc.queryForList("select user_id from devices where fcm_token = ?", UUID.class, phone))
                .containsExactly(now.id());
    }

    @Test
    void theExportHoldsWhatIsStoredAboutTheUser() {
        TestProvider salon = newProvider();
        TestUser client = newUser();
        TestUser other = newUser();
        created(join(salon, client));
        created(join(salon, other));
        created(call("POST", "/api/v1/providers/" + salon.id() + "/ratings?value=4", client.token(), null));
        created(call("POST", "/api/v1/users/me/device", client.token(),
                Map.of("fcmToken", "secret-token", "platform", "IOS")));

        Response export = created(call("GET", "/api/v1/users/me/export", client.token(), null));

        assertThat(export.text("email")).isEqualTo(client.email());
        JsonNode records = export.json().get("records");
        assertThat(records.get("queueVisits")).hasSize(1);
        assertThat(records.get("reviews")).hasSize(1);
        assertThat(records.get("reviews").get(0).get("value").asInt()).isEqualTo(4);
        assertThat(records.get("securityEvents")).isNotEmpty();
        assertThat(records.get("devices")).hasSize(1);
        assertThat(export.body()).doesNotContain("secret-token", other.id().toString(), other.email());
    }

    @Test
    void accountsFromBeforeTheKeyedHashesStillWork() {
        TestUser user = newUser();
        String stored = jdbc.queryForObject("select primary_email from users where id = ?", String.class, user.id());
        jdbc.update("update users set primary_email_hash = ?, primary_email = ? where id = ?",
                DigestUtils.sha256Hex(user.email()), stored.substring("v1:".length()), user.id());
        assertThat(tryLogin(user.email(), PASSWORD).isSuccess()).isFalse();

        upgrade.afterSingletonsInstantiated();

        TestUser again = login(user.id(), user.email());
        assertThat(call("GET", "/api/v1/users/me", again.token(), null).body()).contains(user.email());
        assertThat(jdbc.queryForObject("select primary_email from users where id = ?", String.class, user.id()))
                .startsWith("v1:");
    }

    @Test
    void tenThousandAccountsAreConvertedInSeconds() {
        String marker = "+2127";
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            String phone = marker + (10_000_000 + i);
            rows.add(new Object[]{UUID.randomUUID(), AesGcmCrypto.encrypt(phone).substring("v1:".length()),
                    DigestUtils.sha256Hex(phone)});
        }
        jdbc.batchUpdate("insert into users (id, primary_phone, primary_phone_hash, status, timezone, created_at, "
                + "updated_at) values (?, ?, ?, 'PENDING', 'drill', now(), now())", rows);
        try {
            Instant start = Instant.now();
            upgrade.afterSingletonsInstantiated();
            Duration took = Duration.between(start, Instant.now());
            System.out.println("Converted 10,000 accounts in " + took.toMillis() + " ms");

            assertThat(took).isLessThan(Duration.ofSeconds(30));
            assertThat(count("select count(*) from users where timezone = 'drill' and length(primary_phone_hash) = 43"
                    + " and primary_phone like 'v1:%'")).isEqualTo(10_000);
        } finally {
            jdbc.update("delete from users where timezone = 'drill'");
        }
    }

    private Response signUp(String email) {
        return call("POST", "/api/v1/auth/signup", null,
                Map.of("email", email, "password", PASSWORD, "firstName", "Test", "lastName", "User"));
    }

    private Response verify(String email) {
        return call("POST", "/api/v1/auth/verify-email", null, Map.of("email", email, "code", "wrong-code"));
    }

    private Response resend(String email) {
        return call("POST", "/api/v1/auth/resend-verification", null, Map.of("email", email));
    }

    private static String message(Response response) {
        return response.text("message");
    }

    private Response loginFrom(String address, String email, String password) {
        return call("POST", "/api/v1/auth/login", null,
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}",
                "Content-Type", "application/json", "X-Forwarded-For", address);
    }
}
