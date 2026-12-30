package ma.nobti.regression;

import ma.nobti.activity.infra.ActivitySummaryJob;
import ma.nobti.activity.infra.DemandHours;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityVisitRegressionTest extends RegressionTestSupport {

    @Autowired ActivitySummaryJob summaries;
    @Autowired DemandHours hours;

    private void next(TestProvider salon) {
        created(call("POST", "/api/v1/queues/providers/self/next", salon.token(), null));
    }

    private List<Map<String, Object>> visits(UUID providerId) {
        return jdbc.queryForList("select * from activity.visit where provider_id = ? order by known_at", providerId);
    }

    @Test
    void aVisitIsFilledAndCanBeBuiltAgain() {
        TestProvider salon = newProvider();
        created(join(salon, newUser()));
        created(join(salon, newUser()));
        next(salon);
        next(salon);
        eventually(() -> assertThat(count("select count(*) from activity.visit where provider_id = ? "
                + "and outcome = 'COMPLETED'", salon.id())).isOne());
        eventually(() -> assertThat(count("select count(*) from activity.visit where provider_id = ? "
                + "and waited_minutes is not null", salon.id())).isEqualTo(2));
        summaries.recentVisits();
        List<Map<String, Object>> before = visits(salon.id());

        jdbc.update("delete from activity.visit where provider_id = ?", salon.id());
        summaries.rebuild();

        assertThat(visits(salon.id())).isEqualTo(before);
        assertThat(before.getFirst()).containsEntry("quality", "OK").containsEntry("ahead", 0);
    }

    @Test
    void theHourCountsPeopleAndClosedQueues() {
        TestProvider salon = newProvider();
        TestUser client = newUser();
        created(join(salon, client));
        created(call("DELETE", "/api/v1/queues/providers/" + salon.id() + "/leave", client.token(), null));
        eventually(() -> assertThat(count("select count(*) from activity.event where name = 'queue.ended_early' "
                + "and provider_id = ?", salon.id())).isOne());
        Instant hour = jdbc.queryForObject("select occurred_at from activity.event where name = 'queue.joined' "
                + "and provider_id = ?", java.sql.Timestamp.class, salon.id()).toInstant().truncatedTo(ChronoUnit.HOURS);

        hours.fill(hour);
        hours.fill(hour);

        Map<String, Object> row = jdbc.queryForMap("select * from activity.demand_hour where provider_id = ? "
                + "and hour_start = ?", salon.id(), java.sql.Timestamp.from(hour));
        assertThat(row).containsEntry("joined", 1).containsEntry("left_early", 1).containsEntry("longest_queue", 1);
        assertThat(((Number) row.get("open_minutes")).intValue()).isPositive();
    }
}
