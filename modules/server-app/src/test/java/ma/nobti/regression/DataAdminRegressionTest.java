package ma.nobti.regression;

import ma.nobti.activity.infra.QualityJob;
import ma.nobti.identity.domain.service.UserRolePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class DataAdminRegressionTest extends RegressionTestSupport {

    private static final String DATA = "/api/v1/admin/data";

    @Autowired QualityJob quality;
    @Autowired UserRolePort userRoles;

    @Test
    void onlyAdminsSeeIt() {
        assertThat(call("GET", DATA, newUser().token(), null).status()).isEqualTo(403);
        assertThat(call("GET", DATA, admin().token(), null).json().get("recording").asBoolean()).isTrue();
    }

    @Test
    void noEventsAWeekAfterManyIsAProblem() {
        // Far in the future, so events of other tests are not counted.
        Instant busyDay = Instant.parse("2031-03-03T09:00:00Z");
        jdbc.update("insert into activity.event (event_id, name, occurred_at, recorded_at, source) "
                + "select gen_random_uuid(), 'queue.opened', ?, ?, 'server' from generate_series(1, 30)",
                Timestamp.from(busyDay), Timestamp.from(busyDay.plusSeconds(2)));

        quality.check(busyDay.plus(Duration.ofDays(1)));
        quality.check(busyDay.plus(Duration.ofDays(8)));

        assertThat(count("select count(*) from activity.quality_check where day = '2031-03-04' "
                + "and name = 'SECONDS_TO_STORE' and value = 2 and not failed")).isOne();
        assertThat(count("select count(*) from activity.quality_check where day = '2031-03-11' "
                + "and name = 'EVENTS_AGAINST_LAST_WEEK' and value = 0 and failed")).isOne();
    }

    @Test
    void visitsOfATestBusinessAreMarkedAndUnmarked() {
        TestProvider salon = newProvider();
        created(join(salon, newUser()));
        String marked = "select count(*) from activity.visit where provider_id = ? and quality = 'TEST_BUSINESS'";
        eventually(() -> assertThat(count("select count(*) from activity.visit where provider_id = ?", salon.id())).isOne());
        TestUser admin = admin();

        created(call("PUT", DATA + "/test-businesses/" + salon.id(), admin.token(), null));
        assertThat(count(marked, salon.id())).isOne();
        created(call("DELETE", DATA + "/test-businesses/" + salon.id(), admin.token(), null));
        assertThat(count(marked, salon.id())).isZero();
    }

    private TestUser admin() {
        TestUser user = newUser();
        userRoles.assignRole(user.id(), "ADMIN");
        return user;
    }
}
