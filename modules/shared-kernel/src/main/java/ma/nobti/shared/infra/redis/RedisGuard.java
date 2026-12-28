package ma.nobti.shared.infra.redis;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Keeps the application working without Redis. Every use of Redis goes through here and says what to do
 * instead. After a few failures Redis is left alone for some seconds, so that requests do not each wait for
 * a timeout.
 */
@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisGuard {

    private static final Logger log = LoggerFactory.getLogger(RedisGuard.class);

    private final CircuitBreaker breaker;

    public RedisGuard() {
        this(Duration.ofSeconds(5));
    }

    RedisGuard(Duration pause) {
        breaker = CircuitBreaker.of("redis", CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(3)
                .failureRateThreshold(50)
                .waitDurationInOpenState(pause)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .permittedNumberOfCallsInHalfOpenState(2)
                .recordExceptions(DataAccessException.class)
                .build());
        breaker.getEventPublisher().onStateTransition(event -> {
            switch (event.getStateTransition().getToState()) {
                case OPEN -> log.error("Redis is not available, continuing without it");
                case CLOSED -> log.info("Redis is available again");
                default -> { }
            }
        });
    }

    public <T> T call(Supplier<T> withRedis, Supplier<T> withoutRedis) {
        try {
            return breaker.executeSupplier(withRedis);
        } catch (CallNotPermittedException | DataAccessException e) {
            log.debug("Redis call failed: {}", e.getMessage());
            return withoutRedis.get();
        }
    }

    public void run(Runnable withRedis, Runnable withoutRedis) {
        call(() -> {
            withRedis.run();
            return null;
        }, () -> {
            withoutRedis.run();
            return null;
        });
    }

    public boolean isDown() {
        return breaker.getState() == CircuitBreaker.State.OPEN;
    }

    /** For failures of calls that cannot go through {@link #call}, such as those of Spring's cache annotations. */
    public void recordFailure(RuntimeException e) {
        breaker.onError(0, breaker.getTimestampUnit(), e);
    }

    public void onRecovery(Runnable action) {
        breaker.getEventPublisher().onStateTransition(event -> {
            if (event.getStateTransition().getToState() == CircuitBreaker.State.CLOSED) {
                action.run();
            }
        });
    }
}
