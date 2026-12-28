package ma.noba.identity.infrastructure;

import lombok.RequiredArgsConstructor;
import ma.noba.identity.domain.service.LoginAttemptLimiter;
import ma.noba.shared.infra.redis.RedisGuard;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/** Counts in memory while Redis is not available. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisLoginAttemptLimiter implements LoginAttemptLimiter {

    private static final int MAX_ATTEMPTS = 5;
    private static final int LOCKOUT_MINUTES = 15;
    private static final String PREFIX = "login:attempts:";

    /** One script: a counter without an expiry would lock the account for good. */
    private static final DefaultRedisScript<Long> COUNT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if redis.call('TTL', KEYS[1]) < 0 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final RedisGuard guard;
    private final InMemoryLoginAttemptLimiter memory = new InMemoryLoginAttemptLimiter();

    @Override
    public boolean isAllowed(String key) {
        return guard.call(() -> {
            String count = redis.opsForValue().get(PREFIX + key);
            return count == null || Integer.parseInt(count) < MAX_ATTEMPTS;
        }, () -> memory.isAllowed(key));
    }

    @Override
    public void recordFailure(String key) {
        guard.run(() -> redis.execute(COUNT, List.of(PREFIX + key), String.valueOf(LOCKOUT_MINUTES * 60)),
                () -> memory.recordFailure(key));
    }

    @Override
    public void reset(String key) {
        memory.reset(key);
        guard.run(() -> redis.delete(PREFIX + key), () -> { });
    }
}
