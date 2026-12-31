package ma.nobti.regression;

import ma.nobti.activity.infra.ActivityWriter;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityLogRegressionTest extends RegressionTestSupport {

    @Autowired ActivityLog activity;
    @Autowired ActivityWriter writer;
    @Autowired PlatformTransactionManager transactions;

    private int events(String name, UUID providerId) {
        return count("select count(*) from activity.event where name = ? and provider_id = ?", name, providerId);
    }

    @Test
    void joiningIsStoredOnceAndWithoutTheAccount() {
        TestProvider salon = newProvider();
        TestUser client = newUser();

        created(join(salon, client));

        eventually(() -> assertThat(events("queue.joined", salon.id())).isOne());
        Map<String, Object> row = jdbc.queryForMap(
                "select subject_id, visit_id, props::text as props from activity.event where name = 'queue.joined' "
                        + "and provider_id = ?", salon.id());
        assertThat(row.get("subject_id")).isNotNull().isNotEqualTo(client.id());
        assertThat(count("select count(*) from queue_member where id = ?", row.get("visit_id"))).isOne();
        assertThat(row.get("props").toString()).contains("promisedMax", "minutesSinceOpen", "staff")
                .doesNotContain(client.id().toString());
    }

    @Test
    void aBrokenSchemaStopsNobodyAndLosesNothing() {
        TestProvider salon = newProvider();
        jdbc.execute("alter table activity.event rename to event_broken");
        try {
            created(join(salon, newUser()));
            eventually(() -> assertThat(count("select count(*) from event_task where handler = 'activity' "
                    + "and attempts > 0 and payload like ?", "%" + salon.id() + "%")).isPositive());
        } finally {
            jdbc.execute("alter table activity.event_broken rename to event");
        }

        eventually(() -> {
            // Each time, because the writer can still be recording a failure that moves the next attempt by an hour.
            jdbc.update("update event_task set next_attempt_at = now() where handler = 'activity'");
            assertThat(events("queue.joined", salon.id())).isOne();
        });
    }

    @Test
    void whatDidNotHappenIsNotRecordedButARefusalIs() {
        UUID provider = UUID.randomUUID();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            activity.record(ActivityEvent.of(ActivityName.QUEUE_PAUSED, provider, null, null));
            activity.recordAnyway(ActivityEvent.of(ActivityName.QUEUE_JOIN_REFUSED, provider, null, null));
            status.setRollbackOnly();
        });

        eventually(() -> assertThat(events("queue.join_refused", provider)).isOne());
        assertThat(events("queue.paused", provider)).isZero();
    }

    @Test
    void anErasedAccountGetsNoNewLink() {
        TestUser user = newUser();
        jdbc.update("update users set purged_at = now() where id = ?", user.id());
        UUID provider = UUID.randomUUID();

        activity.record(ActivityEvent.of(ActivityName.WAITLIST_JOINED, provider, user.id(), null));

        eventually(() -> assertThat(events("waitlist.joined", provider)).isOne());
        assertThat(count("select count(*) from activity.subject where user_id = ?", user.id())).isZero();
        assertThat(count("select count(*) from activity.event where provider_id = ? and subject_id is not null",
                provider)).isZero();
    }

    /** Prints how fast it is; one run of the writer must keep up with a very busy minute. */
    @Test
    void aThousandEventsAreWrittenInOneRun() {
        UUID provider = UUID.randomUUID();
        for (int i = 0; i < 1000; i++) {
            activity.record(ActivityEvent.of(ActivityName.QUEUE_STATE, provider, null, null).with("waiting", i));
        }
        long start = System.nanoTime();
        writer.write();
        eventually(() -> assertThat(events("queue.state", provider)).isEqualTo(1000));
        System.out.println("1000 events: " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    @Test
    void theNextMonthsHaveTheirOwnTables() {
        jdbc.execute("select activity.make_partitions(3)");
        assertThat(count("select count(*) from pg_inherits where inhparent = 'activity.event'::regclass"))
                .isGreaterThanOrEqualTo(5);
        assertThat(count("select count(*) from activity.event_default")).isZero();
    }
}
