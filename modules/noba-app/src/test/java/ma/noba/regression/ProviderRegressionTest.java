package ma.noba.regression;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderRegressionTest extends RegressionTestSupport {

    @Autowired EntityManagerFactory entityManagerFactory;

    @Test
    @Disabled("Enabled in PR 2.1 — P1-01")
    void listingQueryCountDoesNotGrowWithThePageSize() {
        for (int i = 0; i < 25; i++) {
            UUID id = UUID.randomUUID();
            jdbc.update("insert into provider(id, user_id, name, category, status, created_at, updated_at) "
                    + "values (?, ?, 'Listed', 'Hair', 'ACTIVE', now(), now())", id, existingUserId());
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long small = statementsForPageOf(5, statistics);
            long large = statementsForPageOf(25, statistics);

            // A few statements of slack for scheduled jobs running at the same time.
            assertThat(large).isLessThanOrEqualTo(small + 5);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private long statementsForPageOf(int size, Statistics statistics) {
        statistics.clear();
        created(call("GET", "/api/v1/providers?size=" + size, null, null));
        return statistics.getPrepareStatementCount();
    }

    @Test
    @Disabled("Enabled in PR 2.1 — P1-23")
    void providerStatusIsIndexed() {
        assertThat(jdbc.queryForList("select indexdef from pg_indexes where tablename = 'provider'", String.class))
                .anyMatch(definition -> definition.contains("(status"));
    }

    @Test
    @Disabled("Enabled in PR 2.3 — P1-05")
    void aUserGetsOnlyOneProviderProfile() {
        TestUser user = newUser();

        inParallel(6, i -> call("POST", "/api/v1/providers/self", user.token(),
                Map.of("name", "Duplicate", "category", "Hair")));

        assertThat(count("select count(*) from provider where user_id = ?", user.id())).isOne();
    }

    @Test
    @Disabled("Enabled in PR 2.4 — P1-06")
    void bookingNeedsAnAvailableSlotAndTheProvidersOwnService() {
        TestProvider provider = newProvider();
        UUID foreignService = newService(newProvider(), 50);
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);

        assertThat(book(provider, foreignService, start, Duration.ofMinutes(30)).status())
                .as("another provider's service").isBetween(400, 499);
        assertThat(book(provider, newService(provider, 50), start, Duration.ofDays(20)).status())
                .as("20-day booking without availability").isBetween(400, 499);
    }

    private Response book(TestProvider provider, UUID service, Instant start, Duration length) {
        return call("POST", "/api/v1/providers/" + provider.id() + "/appointments", newUser().token(),
                Map.of("providerId", provider.id().toString(), "serviceId", service.toString(),
                        "startTime", start.toString(), "endTime", start.plus(length).toString()));
    }

    @Test
    @Disabled("Enabled in PR 2.6 — P1-08")
    void idempotencyKeysAreNotSharedBetweenUsers() {
        String key = UUID.randomUUID().toString();

        Response first = created(call("POST", "/api/v1/referrals/create", newUser().token(), null,
                "Idempotency-Key", key));
        Response second = created(call("POST", "/api/v1/referrals/create", newUser().token(), null,
                "Idempotency-Key", key));

        assertThat(second.body()).isNotEqualTo(first.body());
    }
}
