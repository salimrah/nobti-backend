package ma.noba.regression;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class QueueRegressionTest extends RegressionTestSupport {

    @Test
    @Disabled("Enabled in PR 2.2 — P1-02")
    void parallelJoinsAllSucceedWithUniquePositions() {
        TestProvider provider = newProvider();
        List<TestUser> clients = IntStream.range(0, 10).mapToObj(i -> newUser()).toList();

        var results = inParallel(10, i -> join(provider, clients.get(i)));

        assertThat(results).allMatch(Response::isSuccess);
        assertThat(jdbc.queryForList("select m.position from queue_member m join queue q on q.id = m.queue_id "
                + "where q.provider_id = ? order by m.position", Integer.class, provider.id()))
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    @Disabled("Enabled in PR 2.2 — P1-03")
    void clientCannotChooseItsPriority() {
        TestProvider provider = newProvider();
        TestUser first = newUser();
        created(join(provider, first));

        call("POST", "/api/v1/queues/providers/" + provider.id() + "/join?priority=EMERGENCY",
                newUser().token(), null);

        assertThat(count("select m.position from queue_member m join queue q on q.id = m.queue_id "
                + "where q.provider_id = ? and m.client_id = ?", provider.id(), first.id())).isOne();
    }

    @Test
    @Disabled("Enabled in PR 2.2 — P1-03")
    void pausedQueueCannotBeJoined() {
        TestProvider provider = newProvider();
        created(join(provider, newUser()));
        created(call("POST", "/api/v1/queues/providers/self/pause", provider.token(), null));

        assertThat(join(provider, newUser()).status()).isIn(400, 409);
    }

    @Test
    @Disabled("Enabled in PR 2.3 — P1-04")
    void completedVisitIsRecordedInHistoryAndAnalytics() {
        TestProvider provider = newProvider();
        created(join(provider, newUser()));
        created(join(provider, newUser()));
        // The first call starts serving client 1, the second completes that visit.
        created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
        created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));

        await().atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            assertThat(count("select count(*) from user_service_history where provider_id = ?", provider.id()))
                    .isPositive();
            assertThat(count("select count(*) from queue_analytics_snapshot where provider_id = ?", provider.id()))
                    .isPositive();
        });
    }
}
