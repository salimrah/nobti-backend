package ma.noba.regression;

import ma.noba.identity.infrastructure.RedisRateLimiterService;
import ma.noba.shared.infra.ratelimit.RateLimitProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs with the production limits instead of the relaxed ones used by the other tests. */
@TestPropertySource(inheritProperties = false, properties = "RATE_LIMIT_AUTH=7")
class RateLimitRegressionTest extends RegressionTestSupport {

    @Autowired StringRedisTemplate redis;
    @Autowired RedisRateLimiterService authLimiter;
    @Autowired RateLimitProperties properties;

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

    @Test
    void repeatedAuthRequestsFromOneClientAreLimited() {
        List<Integer> statuses = IntStream.range(0, 8)
                .mapToObj(i -> call("GET", "/api/v1/auth/hello", null, null).status()).toList();

        assertThat(statuses).startsWith(200).endsWith(429);
    }

    @Test
    void repeatedApiRequestsFromOneClientAreLimited() {
        List<Integer> statuses = IntStream.range(0, 101)
                .mapToObj(i -> call("GET", "/api/v1/providers?size=1", null, null).status()).toList();

        assertThat(statuses).startsWith(200).endsWith(429);
    }

    @Test
    @Disabled("Enabled in PR 1.3 — P0-03")
    void clientsBehindTheProxyDoNotShareTheAuthLimit() {
        assertThat(statuses(8, "/api/v1/auth/hello", "X-Forwarded-For", "203.0.113.")).containsOnly(200);
    }

    @Test
    @Disabled("Enabled in PR 1.3 — P0-03")
    void furtherRequestsDoNotExtendTheWindow() {
        String key = "test:" + UUID.randomUUID();
        authLimiter.tryConsume(key, 1);
        redis.expire("rate_limit:" + key, 10, TimeUnit.SECONDS);

        authLimiter.tryConsume(key, 1);

        assertThat(redis.getExpire("rate_limit:" + key)).isLessThanOrEqualTo(10);
    }

    @Test
    @Disabled("Enabled in PR 2.6 — P1-11")
    void changingTheRealIpHeaderDoesNotAvoidTheLimit() {
        assertThat(statuses(130, "/api/v1/providers?size=1", "X-Real-IP", "10.9.8.")).contains(429);
    }

    @Test
    @Disabled("Enabled in PR 2.6 — P1-11")
    void configuredAuthLimitIsUsed() {
        assertThat(properties.getLimits().get("/api/v1/auth").maxRequests()).isEqualTo(7);
    }
}
