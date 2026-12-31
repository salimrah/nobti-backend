package ma.nobti.regression;

import ma.nobti.identity.infra.ratelimit.RedisRateLimiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs with the production limits instead of the relaxed ones used by the other tests. */
@TestPropertySource(inheritProperties = false, properties = "RATE_LIMIT_AUTH=7")
class RateLimitRegressionTest extends RegressionTestSupport {

    @Autowired StringRedisTemplate redis;
    @Autowired RedisRateLimiterService authLimiter;

    /** Every test class shares one Redis, so counters from other tests must not leak in. */
    @BeforeEach
    void clearCounters() {
        redis.execute((RedisCallback<Void>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
    }

    private List<Integer> statuses(int requests, String path, String header, String addressPrefix) {
        return IntStream.rangeClosed(1, requests)
                .mapToObj(i -> call("GET", path, null, null, header, addressPrefix + i).status())
                .toList();
    }

    private Response login(String clientIp) {
        return loginAt("/api/v1/auth/login", clientIp);
    }

    private Response loginAt(String path, String clientIp) {
        return call("POST", path, null, Map.of("email", "nobody@example.com", "password", PASSWORD),
                "Content-Type", "application/json", "X-Forwarded-For", clientIp);
    }

    @Test
    void configuredLimitAppliesPerClientIp() {
        for (int i = 0; i < 7; i++) {
            assertThat(login("203.0.113.1").status()).isNotEqualTo(429);
        }

        Response limited = login("203.0.113.1");
        assertThat(limited.status()).isEqualTo(429);
        assertThat(limited.text("message")).isNotBlank();
        assertThat(login("203.0.113.2").status()).as("another client").isNotEqualTo(429);
    }

    @Test
    void loginAttemptsDoNotBlockTokenRefresh() {
        for (int i = 0; i < 8; i++) {
            login("203.0.113.1");
        }

        Response refresh = call("POST", "/api/v1/auth/token/refresh", null, Map.of("refreshToken", "unknown"),
                "Content-Type", "application/json", "X-Forwarded-For", "203.0.113.1");

        assertThat(refresh.status()).isNotEqualTo(429);
    }

    @Test
    void encodedPathsAreCountedToo() {
        for (int i = 0; i < 7; i++) {
            loginAt("/api/v1/%61uth/login", "203.0.113.1");
        }

        assertThat(login("203.0.113.1").status()).isEqualTo(429);
    }

    @Test
    void repeatedApiRequestsFromOneClientAreLimited() {
        List<Integer> statuses = IntStream.range(0, 101)
                .mapToObj(i -> call("GET", "/api/v1/providers?size=1", null, null).status()).toList();

        assertThat(statuses).startsWith(200).endsWith(429);
    }

    @Test
    void clientsBehindTheProxyDoNotShareTheAuthLimit() {
        assertThat(statuses(8, "/api/v1/auth/hello", "X-Forwarded-For", "203.0.113.")).containsOnly(200);
    }

    @Test
    void furtherRequestsDoNotExtendTheWindow() {
        String key = "test:" + UUID.randomUUID();
        authLimiter.tryConsume(key, 1);
        redis.expire("rate_limit:" + key, 10, TimeUnit.SECONDS);

        authLimiter.tryConsume(key, 1);

        assertThat(redis.getExpire("rate_limit:" + key)).isLessThanOrEqualTo(10);
    }

    @Test
    void changingTheRealIpHeaderDoesNotAvoidTheLimit() {
        assertThat(statuses(130, "/api/v1/providers?size=1", "X-Real-IP", "10.9.8.")).contains(429);
    }

    @Test
    void theForwardedHeaderDoesNotAvoidTheLimits() {
        assertThat(statuses(130, "/api/v1/providers?size=1", "Forwarded", "for=10.9.8.")).contains(429);
        assertThat(statuses(8, "/api/v1/auth/hello", "Forwarded", "for=10.9.8.")).contains(429);
    }

    @Test
    void differentIdsShareTheLimitOfTheirRoute() {
        List<Integer> statuses = IntStream.range(0, 101)
                .mapToObj(i -> call("GET", "/api/v1/providers/" + UUID.randomUUID(), null, null).status()).toList();

        assertThat(statuses).endsWith(429);
    }

    @Test
    void queuesHaveTheirOwnConfiguredLimit() {
        String path = "/api/v1/queues/providers/" + UUID.randomUUID() + "/status";
        List<Integer> statuses = IntStream.range(0, 61).mapToObj(i -> call("GET", path, null, null).status()).toList();

        assertThat(statuses.subList(0, 60)).doesNotContain(429);
        assertThat(statuses).endsWith(429);
    }
}
