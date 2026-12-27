package ma.noba.regression;

import java.nio.charset.StandardCharsets;
import java.io.UncheckedIOException;
import java.io.IOException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.core.io.ClassPathResource;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProviderRegressionTest extends RegressionTestSupport {

    @Autowired PlatformTransactionManager transactions;

    @Autowired EntityManagerFactory entityManagerFactory;

    @Test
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
            long loaded = statistics.getEntityLoadCount();

            // A few statements of slack for scheduled jobs running at the same time.
            assertThat(large).isLessThanOrEqualTo(small + 5);
            // Only the page itself is loaded, not the whole table (plus a few rows per provider).
            assertThat(loaded).isLessThanOrEqualTo(25 * 4);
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
    void pageSizeIsCappedAndTheSortParameterIsIgnored() {
        Response response = created(call("GET", "/api/v1/providers?size=2000&sort=nope,desc", null, null));

        assertThat(response.text("size")).isEqualTo("100");
    }

    @Test
    void listingShowsRatingTierAndOpeningHoursOfEachProvider() {
        String category = "C" + UUID.randomUUID().toString().substring(0, 8);
        TestProvider rated = newProvider();
        TestProvider plain = newProvider();
        jdbc.update("update provider set category = ?, status = 'ACTIVE' where id in (?, ?)",
                category, rated.id(), plain.id());
        jdbc.update("update provider_subscription set tier = 'PREMIUM' where provider_id = ?", rated.id());
        for (int value : new int[]{3, 4}) {
            jdbc.update("insert into provider_rating(id, provider_id, customer_id, value, created_at, updated_at) "
                    + "values (?, ?, ?, ?, now(), now())", UUID.randomUUID(), rated.id(), newUser().id(), value);
        }

        String body = created(call("GET", "/api/v1/providers/search?category=" + category, null, null)).body();

        assertThat(JsonPath.<List<Double>>read(body, "$.content[?(@.id=='" + rated.id() + "')].averageRating"))
                .containsExactly(3.5);
        assertThat(JsonPath.<List<Integer>>read(body, "$.content[?(@.id=='" + plain.id() + "')].ratingCount"))
                .containsExactly(0);
        assertThat(JsonPath.<List<String>>read(body, "$.content[?(@.id=='" + rated.id() + "')].subscriptionTier"))
                .containsExactly("PREMIUM");
        assertThat(JsonPath.<List<String>>read(body, "$.content[?(@.id=='" + plain.id() + "')].subscriptionTier"))
                .containsExactly("FREE");
    }

    @Test
    void nearbyProvidersComeNearestFirst() {
        double lat = -40 - Math.random() * 10;
        List<UUID> nearestFirst = List.of(newProvider().id(), newProvider().id(), newProvider().id());
        // Placed in reverse, the first exactly at the searched position.
        for (int i = 2; i >= 0; i--) {
            jdbc.update("update provider set status = 'ACTIVE', latitude = ?, longitude = 100 where id = ?",
                    lat + i * 0.01, nearestFirst.get(i));
        }

        String body = created(call("GET", "/api/v1/providers/nearby?lat=" + lat + "&lon=100&radiusKm=5", null, null)).body();

        assertThat(JsonPath.<List<String>>read(body, "$.content[*].id"))
                .containsExactlyElementsOf(nearestFirst.stream().map(UUID::toString).toList());
    }

    @Test
    void providerStatusIsIndexed() {
        assertThat(jdbc.queryForList("select indexdef from pg_indexes where tablename = 'provider'", String.class))
                .anyMatch(definition -> definition.contains("(status"));
    }

    @Test
    void aUserGetsOnlyOneProviderProfile() {
        TestUser user = newUser();

        var results = inParallel(6, i -> call("POST", "/api/v1/providers/self", user.token(),
                Map.of("name", "Duplicate", "category", "Hair")));

        assertThat(results).extracting(Response::status).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(count("select count(*) from provider where user_id = ?", user.id())).isOne();
        assertThat(call("POST", "/api/v1/providers/self", user.token(), Map.of("name", "Again", "category", "Hair")).status())
                .isEqualTo(409);
    }

    /** Runs the migration again on a database with duplicates, and rolls everything back. */
    @Test
    void migrationKeepsTheActiveProfileAndNeverDeletesUsedOnes() {
        TestProvider active = newProvider();
        UUID user = jdbc.queryForObject("select user_id from provider where id = ?", UUID.class, active.id());
        UUID duplicate = UUID.randomUUID();
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            jdbc.execute("drop index uq_provider_user");
            jdbc.update("insert into provider (id, user_id, name, status, created_at, updated_at) "
                    + "values (?, ?, 'Older', 'PENDING', now() - interval '1 day', now())", duplicate, user);
            jdbc.update("insert into business_hours (provider_id, day_of_week, created_at, updated_at) "
                    + "values (?, 1, now(), now())", duplicate);
            jdbc.execute("savepoint before_migration");

            jdbc.update("insert into provider_rating (provider_id, customer_id, value, created_at, updated_at) "
                    + "values (?, ?, 5, now(), now())", duplicate, user);
            assertThatThrownBy(() -> jdbc.execute(oneProviderPerUser())).hasMessageContaining("provider_rating");
            jdbc.execute("rollback to savepoint before_migration");

            jdbc.execute(oneProviderPerUser());
            assertThat(jdbc.queryForList("select id from provider where user_id = ?", UUID.class, user))
                    .containsExactly(active.id());
        });
    }

    private static String oneProviderPerUser() {
        try (var in = new ClassPathResource("db/migration/V20261227_1500__one_provider_per_user.sql").getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
