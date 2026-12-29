package ma.nobti.regression;

import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.port.service.QueueMemberRepository;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class QueueRegressionTest extends RegressionTestSupport {

    @Autowired QueueMemberRepository members;

    @Test
    void parallelJoinsAllSucceedWithUniquePositions() {
        TestProvider provider = newProvider();
        List<TestUser> clients = IntStream.range(0, 50).mapToObj(i -> newUser()).toList();

        var results = inParallel(50, i -> join(provider, clients.get(i)));

        assertThat(results).allMatch(Response::isSuccess);
        assertThat(jdbc.queryForList("select m.position from queue_member m join queue q on q.id = m.queue_id "
                + "where q.provider_id = ? order by m.position", Integer.class, provider.id()))
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 50).boxed().toList());
    }

    @Test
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
    void pausedQueueCannotBeJoined() {
        TestProvider provider = newProvider();
        created(join(provider, newUser()));
        created(call("POST", "/api/v1/queues/providers/self/pause", provider.token(), null));

        assertThat(join(provider, newUser()).status()).isIn(400, 409);
    }

    @Test
    void onlyTheProviderChangesAPriority() {
        TestProvider provider = newProvider();
        created(join(provider, newUser()));
        TestUser second = newUser();
        String member = created(join(provider, second)).text("memberId");
        String path = "/api/v1/queues/providers/self/members/" + member + "/priority?priority=URGENT";

        assertThat(call("PUT", path, second.token(), null).status()).isEqualTo(403);
        assertThat(call("PUT", path, provider.token(), null).status()).as("priority queue is off").isEqualTo(400);
        created(call("PUT", "/api/v1/providers/self/priority-queue?enabled=true", provider.token(), null));
        created(call("PUT", path, provider.token(), null));

        assertThat(created(call("GET", "/api/v1/queues/providers/" + provider.id() + "/my-position",
                second.token(), null)).text("position")).isEqualTo("1");
    }

    @Test
    void finishedVisitsAreKeptButNoLongerInTheLine() {
        TestProvider provider = newProvider();
        for (int i = 0; i < 3; i++) {
            created(join(provider, newUser()));
        }
        for (int i = 0; i < 3; i++) {
            created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
        }
        TestUser returning = newUser();
        created(join(provider, returning));

        assertThat(count("select m.position from queue_member m join queue q on q.id = m.queue_id "
                + "where q.provider_id = ? and m.client_id = ?", provider.id(), returning.id())).isEqualTo(2);
        String analytics = created(call("GET", "/api/v1/queues/providers/self/analytics/today",
                provider.token(), null)).body();
        assertThat(analytics).contains("\"customersServedToday\":2", "\"currentQueueLength\":2");
        // Leaving and joining again must work as well.
        assertThat(call("DELETE", "/api/v1/queues/providers/" + provider.id() + "/leave", returning.token(), null)
                .isSuccess()).isTrue();
        created(join(provider, returning));
    }

    @Test
    void nightlyCleanupKeepsRecentVisits() {
        TestProvider provider = newProvider();
        TestUser old = newUser();
        created(join(provider, old));
        created(join(provider, newUser()));
        created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
        created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
        jdbc.update("update queue_member set created_at = now() - interval '91 days' where client_id = ?", old.id());

        members.deleteFinishedBefore(List.of(QueueMemberStatus.COMPLETED, QueueMemberStatus.CANCELLED),
                Instant.now().minus(Duration.ofDays(90)));

        assertThat(count("select count(*) from queue_member m join queue q on q.id = m.queue_id "
                + "where q.provider_id = ?", provider.id())).isOne();
    }

    @Test
    void completedVisitIsRecordedInHistoryAndAnalytics() {
        TestProvider provider = newProvider();
        TestUser first = newUser();
        // The service id comes from the client, so it can be anything.
        created(call("POST", "/api/v1/queues/providers/" + provider.id() + "/join?serviceId=unknown", first.token(), null));
        created(join(provider, newUser()));
        jdbc.update("update provider set name = ? where id = ?", "x".repeat(255), provider.id());

        for (int visits = 0; visits <= 2; visits++) {
            // The first call starts serving client 1, the next ones each complete a visit.
            created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));

            int expected = visits;
            eventually(() -> {
                assertThat(count("select count(*) from user_service_history where provider_id = ?", provider.id()))
                        .isEqualTo(expected);
                assertThat(count("select coalesce(sum(total_served), 0) from queue_analytics_snapshot "
                        + "where provider_id = ?", provider.id())).isEqualTo(expected);
            });
        }

        jdbc.update("update queue_member set created_at = created_at - interval '20 minutes' where client_id = ?", first.id());
        String insights = created(call("GET", "/api/v1/providers/" + provider.id() + "/wait-insights",
                provider.token(), null)).body();
        assertThat(insights).contains("\"totalDataPoints\":2", "\"averageWaitMinutes\":10.0");
    }

    @Test
    void theWaitFollowsTheLengthOfTheChosenService() {
        TestProvider provider = newProvider();
        String hour = service(provider, "PT1H");
        String quarter = service(provider, "PT15M");
        String ofAnother = service(newProvider(), "PT2H");

        TestUser first = newUser();
        created(join(provider, first, hour));
        TestUser second = newUser();
        assertWait(created(join(provider, second, quarter)), 60);
        assertWait(created(join(provider, newUser(), ofAnother)), 75);
        assertWait(created(join(provider, newUser())), 105);

        // The message tells the wait, not the place in the line.
        eventually(() -> assertThat(jdbc.queryForList(
                "select body from notification where user_id = ? and type = 'queue.estimated_wait'",
                String.class, second.id())).containsExactly("Estimated wait: 60 min."));
        eventually(() -> assertThat(jdbc.queryForList(
                "select body from notification where user_id = ? and type = 'queue.turn_soon'",
                String.class, first.id())).containsExactly("It's almost your turn."));
    }

    private String service(TestProvider provider, String duration) {
        return created(call("POST", "/api/v1/providers/self/services", provider.token(),
                Map.of("name", "Cut", "duration", duration, "price", 50, "category", "Hair"))).text("id");
    }

    private Response join(TestProvider provider, TestUser client, String serviceId) {
        return call("POST", "/api/v1/queues/providers/" + provider.id() + "/join?serviceId=" + serviceId,
                client.token(), null);
    }

    /** The clock went on a little since the client joined. */
    private static void assertWait(Response joined, int minutes) {
        assertThat(joined.json().get("estimatedWaitMinutes").asInt()).isBetween(minutes - 1, minutes);
    }

    @Test
    void everyVisitGetsItsOwnTurnNotice() {
        TestProvider provider = newProvider();
        TestUser client = newUser();

        for (int visit = 0; visit < 2; visit++) {
            created(join(provider, client));
            // Starts the visit, then completes it.
            created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
            created(call("POST", "/api/v1/queues/providers/self/next", provider.token(), null));
        }

        // The client has no device, so the push ends as suppressed.
        eventually(() -> assertThat(count("select count(*) from notification n join notification_delivery d "
                + "on d.notification_id = n.id where n.user_id = ? and n.type = 'queue.turn_start' "
                + "and d.channel = 'PUSH' and d.status = 'SUPPRESSED'", client.id())).isEqualTo(2));
    }
}
