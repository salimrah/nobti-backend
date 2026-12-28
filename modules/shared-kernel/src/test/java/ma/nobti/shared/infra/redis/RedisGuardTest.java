package ma.nobti.shared.infra.redis;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RedisGuardTest {

    private final RedisGuard guard = new RedisGuard(Duration.ofMillis(200));
    private final AtomicInteger redisCalls = new AtomicInteger();

    private String failing() {
        return guard.call(() -> {
            redisCalls.incrementAndGet();
            throw new QueryTimeoutException("slow");
        }, () -> "fallback");
    }

    @Test
    void leavesRedisAloneAfterAFewFailuresAndReturnsToIt() throws InterruptedException {
        AtomicInteger recoveries = new AtomicInteger();
        guard.onRecovery(recoveries::incrementAndGet);

        for (int i = 0; i < 20; i++) {
            assertThat(failing()).isEqualTo("fallback");
        }
        assertThat(redisCalls).hasValue(3);
        assertThat(guard.isDown()).isTrue();

        Thread.sleep(500);
        assertThat(guard.call(() -> "redis", () -> "fallback")).isEqualTo("redis");
        assertThat(guard.call(() -> "redis", () -> "fallback")).isEqualTo("redis");
        assertThat(guard.isDown()).isFalse();
        assertThat(recoveries).hasValue(1);
    }

    @Test
    void doesNotHideProgrammingErrors() {
        assertThatThrownBy(() -> guard.call(() -> {
            throw new IllegalArgumentException("bug");
        }, () -> "fallback")).isInstanceOf(IllegalArgumentException.class);
    }
}
