package ma.nobti.regression;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AppActivityRegressionTest extends RegressionTestSupport {

    private static final String PERMISSION = "/api/v1/activity/permission";

    private Map<String, Object> request(UUID id, Instant sentAt) {
        return Map.of("sentAt", sentAt.toString(), "events", List.of(Map.of("id", id, "name", "search.done",
                "occurredAt", sentAt.minusSeconds(5).toString(), "props", Map.of("results", 4))));
    }

    private void allow(TestUser user, boolean granted) {
        created(call("PUT", PERMISSION, user.token(), Map.of("granted", granted, "version", "1")));
    }

    private int stored(UUID id) {
        return count("select count(*) from activity.event where event_id = ?", id);
    }

    @Test
    void onlyWithPermissionAndOnlyOnce() {
        TestUser user = newUser();
        UUID id = UUID.randomUUID();
        assertThat(call("GET", PERMISSION, user.token(), null).json().get("granted").isNull()).isTrue();
        created(call("POST", "/api/v1/activity", user.token(), request(id, Instant.now())));
        assertThat(stored(id)).isZero();

        allow(user, true);
        // The clock of the phone is two hours wrong, and the second try comes a little later.
        created(call("POST", "/api/v1/activity", user.token(), request(id, Instant.now().plusSeconds(7200))));
        created(call("POST", "/api/v1/activity", user.token(), request(id, Instant.now().plusSeconds(7201))));
        assertThat(stored(id)).isOne();
        assertThat(count("select count(*) from user_consents where user_id = ? and ip_address is not null",
                user.id())).isZero();
        assertThat(call("POST", "/api/v1/activity", null, request(id, Instant.now())).status()).isEqualTo(401);
    }

    @Test
    void sayingNoMakesOlderEventsNameless() {
        TestUser user = newUser();
        allow(user, true);
        UUID id = UUID.randomUUID();
        created(call("POST", "/api/v1/activity", user.token(), request(id, Instant.now())));

        allow(user, false);

        assertThat(count("select count(*) from activity.subject s join activity.event e on e.subject_id = s.subject_id "
                + "where e.event_id = ?", id)).isZero();
    }
}
