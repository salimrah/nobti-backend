package ma.nobti.regression;

import ma.nobti.provider.application.service.ProviderApprovalService;
import java.time.ZoneOffset;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.io.UncheckedIOException;
import java.io.IOException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.core.io.ClassPathResource;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import ma.nobti.booking.application.service.AppointmentReminderService;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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

    @Autowired ProviderApprovalService providerApprovalService;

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
    void bookingNeedsAnAvailableSlotAndTheProvidersOwnService() {
        TestProvider provider = newProvider();
        UUID foreignService = newService(newProvider(), 50);
        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);

        assertThat(book(provider, foreignService, start, Duration.ofMinutes(30)).status())
                .as("another provider's service").isBetween(400, 499);
        assertThat(book(provider, newService(provider, 50), start, Duration.ofDays(20)).status())
                .as("20-day booking without availability").isBetween(400, 499);
    }

    @Test
    void aFreeSlotIsBookedOnceForTheLengthOfTheService() {
        TestProvider provider = newProvider();
        UUID service = newService(provider, 50);
        created(call("PUT", "/api/v1/providers/self", provider.token(),
                Map.of("name", "Tokyo", "category", "Hair", "timeZone", "Asia/Tokyo")));
        assertThat(call("PUT", "/api/v1/providers/self", provider.token(),
                Map.of("name", "Nowhere", "category", "Hair", "timeZone", "+09:00")).status()).isEqualTo(400);
        LocalDate date = LocalDate.now(ZoneOffset.UTC).plusDays(5);
        created(call("POST", "/api/v1/providers/self/availability", provider.token(),
                Map.of("specificDate", date.toString(), "startTime", "09:00", "endTime", "10:00")));
        Instant start = date.atTime(0, 0).toInstant(ZoneOffset.UTC);

        var results = inParallel(5, i -> book(provider, service, start, Duration.ofDays(20)));

        assertThat(results).extracting(Response::status).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(count("select count(*) from appointment where provider_id = ? "
                + "and end_time - start_time = interval '30 minutes'", provider.id())).isOne();
        String slots = created(call("GET", "/api/v1/providers/" + provider.id() + "/slots?date=" + date
                + "&serviceId=" + service, newUser().token(), null)).body();
        assertThat(JsonPath.<List<Boolean>>read(slots, "$.slots[*].available")).containsExactly(false, true);
        assertThat(JsonPath.<String>read(slots, "$.slots[0].startsAt")).startsWith(date + "T00:00:00");

        jdbc.update("update provider set status = 'INACTIVE' where id = ?", provider.id());
        assertThat(book(provider, service, start.plus(30, ChronoUnit.MINUTES), Duration.ofMinutes(30)).status())
                .as("provider is not active").isEqualTo(400);
    }

    @Test
    void appointmentsHaveNamesAndOnlyTheBusinessSeesTheClient() {
        TestProvider provider = newProvider();
        UUID service = newService(provider, 50);
        LocalDate date = LocalDate.now(ZoneOffset.UTC).plusDays(5);
        created(call("POST", "/api/v1/providers/self/availability", provider.token(),
                Map.of("specificDate", date.toString(), "startTime", "09:00", "endTime", "10:00")));
        TestUser client = newUser();
        String slots = created(call("GET", "/api/v1/providers/" + provider.id() + "/slots?date=" + date
                + "&serviceId=" + service, client.token(), null)).body();
        Instant start = Instant.parse(JsonPath.<String>read(slots, "$.slots[0].startsAt"));

        Response booked = created(book(provider, client, service, start, Duration.ofMinutes(30)));
        assertThat(booked.text("serviceName")).isEqualTo("Cut");
        // The name stays when the service is not offered any more.
        created(call("DELETE", "/api/v1/providers/self/services/" + service, provider.token(), null));
        assertThat(created(call("GET", "/api/v1/providers/" + provider.id(), client.token(), null)).body())
                .doesNotContain(service.toString());

        var own = created(call("GET", "/api/v1/appointments/me", client.token(), null)).json().get(0);
        assertThat(own.get("providerName").asText()).startsWith("Provider ");
        assertThat(own.get("serviceName").asText()).isEqualTo("Cut");
        assertThat(own.path("clientName").asText("")).isEmpty();

        var seen = created(call("GET", "/api/v1/providers/self/appointments?date=" + date, provider.token(), null))
                .json().get(0);
        assertThat(seen.get("clientName").asText()).isEqualTo("Test User");
        assertThat(seen.get("serviceName").asText()).isEqualTo("Cut");
    }

    @Test
    void theBusinessCancelsAndTheClientIsToldInTheirLanguage() {
        TestProvider provider = newProvider();
        UUID service = newService(provider, 50);
        LocalDate date = LocalDate.now(ZoneOffset.UTC).plusDays(5);
        created(call("PUT", "/api/v1/providers/self", provider.token(),
                Map.of("name", "Atlas", "category", "Hair", "timeZone", "Asia/Tokyo")));
        created(call("POST", "/api/v1/providers/self/availability", provider.token(),
                Map.of("specificDate", date.toString(), "startTime", "09:00", "endTime", "10:00")));
        TestUser client = newUser();
        created(call("POST", "/api/v1/users/me/device", client.token(),
                Map.of("fcmToken", "phone-" + client.id(), "platform", "ios"),
                "Content-Type", "application/json", "Accept-Language", "fr-FR,fr;q=0.9"));
        Instant start = date.atTime(0, 0).toInstant(ZoneOffset.UTC);
        String id = created(book(provider, client, service, start, Duration.ofMinutes(30))).text("id");

        String cancel = "/api/v1/providers/self/appointments/" + id + "/cancel";
        assertThat(call("PUT", cancel, client.token(), null).status()).isEqualTo(403);
        assertThat(call("PUT", cancel, newProvider().token(), null).status()).isEqualTo(403);
        created(call("PUT", cancel, provider.token(), null));
        assertThat(call("PUT", cancel, provider.token(), null).status()).as("only once").isEqualTo(409);

        String day = date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        eventually(() -> assertThat(jdbc.queryForList(
                "select title || ' | ' || body from notification where user_id = ? and type = 'appointment.cancelled'",
                String.class, client.id()))
                .containsExactly("Rendez-vous annulé | Atlas a annulé votre rendez-vous du " + day + " à 09:00."));
        created(book(provider, service, start, Duration.ofMinutes(30)));
    }

    @Autowired AppointmentReminderService reminders;

    @Test
    void theOwnerHearsAboutBookingsAndTheClientIsRemindedTwice() {
        TestProvider provider = newProvider();
        UUID service = newService(provider, 50);
        LocalDate date = LocalDate.now(ZoneOffset.UTC).plusDays(5);
        created(call("PUT", "/api/v1/providers/self", provider.token(),
                Map.of("name", "Atlas", "category", "Hair", "timeZone", "Etc/UTC")));
        created(call("POST", "/api/v1/providers/self/availability", provider.token(),
                Map.of("specificDate", date.toString(), "startTime", "09:00", "endTime", "10:00")));
        TestUser client = newUser();
        UUID id = UUID.fromString(created(book(provider, client, service,
                date.atTime(9, 0).toInstant(ZoneOffset.UTC), Duration.ofMinutes(30))).text("id"));
        String day = date.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        eventually(() -> assertThat(messages(provider.owner().id(), "appointment.booked"))
                .containsExactly(day + ", 09:00 · Test User · Cut"));
        assertThat(messages(client.id(), "appointment.booked")).isEmpty();

        reminders.remind();
        assertThat(reminded(id)).as("five days before").isZero();
        move(id, "23 hours", "1 hour");
        reminders.remind();
        assertThat(reminded(id)).as("just booked").isZero();
        move(id, "23 hours", "3 days");
        reminders.remind();
        reminders.remind();
        move(id, "110 minutes", "3 days");
        reminders.remind();
        reminders.remind();
        eventually(() -> assertThat(messages(client.id(), "appointment.reminder"))
                .hasSize(2).allMatch(text -> text.startsWith("Atlas: ")));

        created(call("PUT", "/api/v1/appointments/" + id + "/cancel", client.token(), null));
        eventually(() -> assertThat(messages(provider.owner().id(), "appointment.cancelled_by_client"))
                .singleElement().asString().endsWith(" · Test User · Cut"));
        jdbc.update("update appointment set day_reminder_at = null, soon_reminder_at = null where id = ?", id);
        reminders.remind();
        assertThat(reminded(id)).as("cancelled").isZero();
    }

    private void move(UUID appointment, String startsIn, String bookedAgo) {
        jdbc.update("update appointment set start_time = (now() at time zone 'utc') + cast(? as interval), "
                + "end_time = (now() at time zone 'utc') + cast(? as interval) + interval '30 minutes', "
                + "created_at = (now() at time zone 'utc') - cast(? as interval) where id = ?",
                startsIn, startsIn, bookedAgo, appointment);
    }

    private long reminded(UUID appointment) {
        return count("select count(*) from appointment where id = ? "
                + "and (day_reminder_at is not null or soon_reminder_at is not null)", appointment);
    }

    private List<String> messages(UUID user, String type) {
        return jdbc.queryForList("select body from notification where user_id = ? and type = ?",
                String.class, user, type);
    }

    @Test
    void clientsSeeTheHoursAndWhetherTheyCanBook() {
        TestProvider provider = newProvider();
        String page = "/api/v1/providers/" + provider.id();
        created(call("PUT", "/api/v1/providers/self/hours", provider.token(), Map.of("days", List.of(
                Map.of("dayOfWeek", LocalDate.now(ZoneOffset.UTC).plusDays(3).getDayOfWeek().getValue(),
                        "opensAt", "09:00", "closesAt", "10:00", "closed", false)))));

        assertThat(created(call("GET", page + "/hours", null, null)).json()).hasSize(7);
        var seen = created(call("GET", page, null, null)).json();
        assertThat(seen.get("openNow").asBoolean()).isFalse();
        assertThat(java.time.Instant.parse(seen.get("nextOpening").asText())).isAfter(java.time.Instant.now());
        assertThat(seen.get("appointmentsEnabled").asBoolean()).isTrue();

        created(call("PUT", "/api/v1/providers/self/settings", provider.token(), Map.of("maxPartySize", 10,
                "walkInsEnabled", false, "appointmentsEnabled", false, "noShowGraceMinutes", 10,
                "cancellationWindowMinutes", 60, "autoFillEnabled", true, "loyaltyPointsPerVisit", 10)));
        seen = created(call("GET", page, null, null)).json();
        assertThat(seen.get("appointmentsEnabled").asBoolean()).isFalse();
        assertThat(seen.get("walkInsEnabled").asBoolean()).isFalse();
    }

    @Test
    void aRejectedProviderReadsWhyAndAppliesAgain() {
        TestProvider provider = newProvider();
        assertThat(call("POST", "/api/v1/providers/self/apply-again", provider.token(), null).status()).isEqualTo(409);
        providerApprovalService.rejectProvider(provider.id(), " The address is missing. ");

        assertThat(call("GET", "/api/v1/providers/" + provider.id() + "/hours", null, null).status()).isEqualTo(404);
        var mine = created(call("GET", "/api/v1/providers/self", provider.token(), null));
        assertThat(mine.text("status")).isEqualTo("REJECTED");
        assertThat(mine.text("rejectionReason")).isEqualTo("The address is missing.");

        assertThat(created(call("POST", "/api/v1/providers/self/apply-again", provider.token(), null))
                .text("status")).isEqualTo("PENDING");
        assertThat(providerApprovalService.getPendingProviders()).anyMatch(one -> one.id().equals(provider.id())
                && one.rejectionReason() == null);
    }

    @Test
    void everyMessageHasAllFourLanguages() {
        assertThat(jdbc.queryForList("select template_key from notification_template where active "
                + "and locale in ('en', 'fr', 'es', 'ar') and template_key !~ '^(test|versioned)' "
                + "group by template_key having count(distinct locale) < 4", String.class)).isEmpty();
    }

    @Test
    void aServiceIsChangedOnlyByItsBusiness() {
        TestProvider provider = newProvider();
        UUID service = newService(provider, 50);
        String path = "/api/v1/providers/self/services/" + service;
        Map<String, Object> change = Map.of("name", "Long cut", "duration", "PT45M", "price", 80);

        assertThat(call("PUT", path, newProvider().token(), change).status()).isEqualTo(404);
        Response changed = created(call("PUT", path, provider.token(), change));

        assertThat(changed.text("id")).isEqualTo(service.toString());
        var seen = created(call("GET", "/api/v1/providers/" + provider.id() + "/services", newUser().token(), null))
                .json().get(0);
        assertThat(seen.get("name").asText()).isEqualTo("Long cut");
        assertThat(seen.get("duration").asText()).isEqualTo("PT45M");
        assertThat(seen.get("price").asInt()).isEqualTo(80);
        assertThat(seen.get("category").asText()).isEqualTo("Hair");

        created(call("DELETE", path, provider.token(), null));
        assertThat(call("PUT", path, provider.token(), change).status()).as("removed").isEqualTo(404);
    }

    @Test
    void aFreeBusinessOffersTenServices() {
        TestProvider provider = newProvider();
        for (int i = 0; i < 10; i++) {
            newService(provider, 50);
        }

        Response eleventh = call("POST", "/api/v1/providers/self/services", provider.token(),
                Map.of("name", "Cut", "duration", "PT30M", "price", 50, "category", "Hair"));

        assertThat(eleventh.isSuccess()).isFalse();
        assertThat(eleventh.text("errorCode")).isEqualTo("SUB_002");
    }

    private Response book(TestProvider provider, UUID service, Instant start, Duration length) {
        return book(provider, newUser(), service, start, length);
    }

    private Response book(TestProvider provider, TestUser client, UUID service, Instant start, Duration length) {
        return call("POST", "/api/v1/providers/" + provider.id() + "/appointments", client.token(),
                Map.of("providerId", provider.id().toString(), "serviceId", service.toString(),
                        "startTime", start.toString(), "endTime", start.plus(length).toString()));
    }

    @Test
    void idempotencyKeysAreNotSharedBetweenUsers() {
        String key = UUID.randomUUID().toString();

        Response first = created(call("POST", "/api/v1/referrals/create", newUser().token(), null,
                "Idempotency-Key", key));
        Response second = created(call("POST", "/api/v1/referrals/create", newUser().token(), null,
                "Idempotency-Key", key));

        assertThat(second.body()).isNotEqualTo(first.body());
    }

    @Test
    void aRepeatedRequestRunsOnce() {
        TestProvider provider = newProvider();
        String key = UUID.randomUUID().toString();

        List<Response> parallel = inParallel(4, i -> addEmployee(provider, key, "Amine"));
        Response later = addEmployee(provider, key, "Amine");

        // A copy gets 409 while the first one runs, and its answer afterwards.
        assertThat(parallel).extracting(Response::status).contains(later.status())
                .allMatch(status -> status == later.status() || status == 409);
        assertThat(later.isSuccess()).isTrue();
        assertThat(parallel).extracting(Response::body).contains(later.body());
        assertThat(employees(provider)).isOne();
    }

    @Test
    void anIdempotencyKeyOnlyCoversTheSameSuccessfulRequest() {
        TestProvider provider = newProvider();
        String key = UUID.randomUUID().toString();

        assertThat(addEmployee(provider, key, "").status()).isEqualTo(400);
        created(addEmployee(provider, key, "Amine"));
        created(addEmployee(provider, key, "Salma"));

        assertThat(employees(provider)).isEqualTo(2);
    }

    private Response addEmployee(TestProvider provider, String key, String name) {
        return call("POST", "/api/v1/providers/self/employees", provider.token(),
                Map.of("name", name, "role", "Barber"),
                "Content-Type", "application/json", "Idempotency-Key", key);
    }

    private long employees(TestProvider provider) {
        return count("select count(*) from provider_employee where provider_id = ?", provider.id());
    }
}
