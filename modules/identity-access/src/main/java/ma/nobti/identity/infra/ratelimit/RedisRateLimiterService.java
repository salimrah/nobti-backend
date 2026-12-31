package ma.nobti.identity.infra.ratelimit;

import ma.nobti.identity.domain.service.RateLimiterService;
import ma.nobti.shared.infra.redis.RedisGuard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;

@Service
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisRateLimiterService implements RateLimiterService {

    private final RedisTemplate<String, String> redisTemplate;
    private final DefaultRedisScript<Boolean> rateLimitScript;

    private final long maxRequests;

    private final long windowMinutes;
    private final RedisGuard guard;
    /** Counts while Redis is not available. */
    private final InMemoryRateLimiterService memory;

    public RedisRateLimiterService(RedisTemplate<String, String> redisTemplate, RedisGuard guard,
                                   @Value("${otp.rate.limit.max-requests:5}") long maxRequests,
                                   @Value("${otp.rate.limit.window-minutes:1}") long windowMinutes) {
        this.guard = guard;
        this.maxRequests = maxRequests;
        this.windowMinutes = windowMinutes;
        this.memory = new InMemoryRateLimiterService(maxRequests, windowMinutes);
        this.redisTemplate = redisTemplate;
        this.rateLimitScript = new DefaultRedisScript<>();
        this.rateLimitScript.setScriptText(
                "local key = KEYS[1]\n" +
                "local tokens = tonumber(ARGV[1])\n" +
                "local max = tonumber(ARGV[2])\n" +
                "local ttl = tonumber(ARGV[3])\n" +
                "local current = redis.call('INCRBY', key, tokens)\n" +
                // Start the window on the first request only, or steady traffic would never leave it.
                "if redis.call('TTL', key) < 0 then redis.call('EXPIRE', key, ttl) end\n" +
                "return current <= max\n"
        );
        this.rateLimitScript.setResultType(Boolean.class);
    }

    @Override
    public boolean tryConsume(String key, long tokens) {
        return tryConsume(key, tokens, maxRequests);
    }

    @Override
    public boolean tryConsume(String key, long tokens, long maxRequests) {
        return tryConsume(key, tokens, maxRequests, windowMinutes, () -> memory.tryConsume(key, tokens, maxRequests));
    }

    @Override
    public boolean tryConsumeHourly(String key, long maxRequests) {
        return tryConsume(key, 1, maxRequests, 60, () -> memory.tryConsumeHourly(key, maxRequests));
    }

    private boolean tryConsume(String key, long tokens, long maxRequests, long windowMinutes, Supplier<Boolean> fallback) {
        String redisKey = "rate_limit:" + key;
        return guard.call(() -> Boolean.TRUE.equals(redisTemplate.execute(
                rateLimitScript,
                List.of(redisKey),
                String.valueOf(tokens),
                String.valueOf(maxRequests),
                String.valueOf(windowMinutes * 60)
        )), fallback);
    }
}