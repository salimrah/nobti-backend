package ma.nobti.shared.infra.ratelimit;

import ma.nobti.shared.infra.redis.RedisGuard;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class ApiRateLimiter {

    private static final String PREFIX = "ratelimit:";

    /** One script, so that a counter can never be left without an expiry. */
    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> COUNT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            local ttl = redis.call('TTL', KEYS[1])
            if ttl < 0 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
                ttl = tonumber(ARGV[1])
            end
            return {count, ttl}
            """, List.class);

    private final StringRedisTemplate redisTemplate;

    private final RedisGuard guard;

    public ApiRateLimiter(StringRedisTemplate redisTemplate, RedisGuard guard) {
        this.redisTemplate = redisTemplate;
        this.guard = guard;
    }

    /** Counts one request. Lets it through while Redis is not available; login has its own limits. */
    public Usage count(String key, int maxRequests, int windowSeconds) {
        return guard.call(() -> {
            List<?> result = redisTemplate.execute(COUNT, List.of(PREFIX + key), String.valueOf(windowSeconds));
            long count = ((Number) result.get(0)).longValue();
            long resetSeconds = ((Number) result.get(1)).longValue();
            return new Usage(count <= maxRequests, Math.max(0, maxRequests - count), resetSeconds);
        }, () -> new Usage(true, maxRequests, 0));
    }

    public record Usage(boolean allowed, long remaining, long resetSeconds) {}
}
