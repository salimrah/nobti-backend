package ma.noba.shared.infra.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class ApiRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(ApiRateLimiter.class);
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

    public ApiRateLimiter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /** Counts one request. Lets it through if Redis fails. */
    public Usage count(String key, int maxRequests, int windowSeconds) {
        try {
            List<?> result = redisTemplate.execute(COUNT, List.of(PREFIX + key), String.valueOf(windowSeconds));
            long count = ((Number) result.get(0)).longValue();
            long resetSeconds = ((Number) result.get(1)).longValue();
            return new Usage(count <= maxRequests, Math.max(0, maxRequests - count), resetSeconds);
        } catch (RuntimeException e) {
            log.warn("Rate limiting is off for this request because Redis failed: {}", e.getMessage());
            return new Usage(true, maxRequests, 0);
        }
    }

    public record Usage(boolean allowed, long remaining, long resetSeconds) {}
}
