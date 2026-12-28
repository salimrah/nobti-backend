package ma.nobti.identity.infrastructure;

import ma.nobti.shared.IdempotencyCache;
import ma.nobti.shared.infra.redis.RedisGuard;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisIdempotencyCache implements IdempotencyCache {

    private final RedisTemplate<String, Object> redisTemplate;

    private final RedisGuard guard;
    /** Used while Redis is not available. */
    private final InMemoryIdempotencyCache memory = new InMemoryIdempotencyCache();

    public RedisIdempotencyCache(RedisTemplate<String, Object> redisTemplate, RedisGuard guard) {
        this.redisTemplate = redisTemplate;
        this.guard = guard;
    }

    @Override
    public String putIfAbsent(String key, String value, int ttlSeconds) {
        return guard.call(() -> {
            Boolean set = redisTemplate.opsForValue().setIfAbsent(key, value, ttlSeconds, TimeUnit.SECONDS);
            return Boolean.TRUE.equals(set) ? value : (String) redisTemplate.opsForValue().get(key);
        }, () -> memory.putIfAbsent(key, value, ttlSeconds));
    }

    @Override
    public void set(String key, String value, int ttlSeconds) {
        guard.run(() -> redisTemplate.opsForValue().set(key, value, ttlSeconds, TimeUnit.SECONDS),
                () -> memory.set(key, value, ttlSeconds));
    }

    @Override
    public String get(String key) {
        return guard.call(() -> {
            Object value = redisTemplate.opsForValue().get(key);
            return value != null ? value.toString() : null;
        }, () -> memory.get(key));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getOrExecute(String key, int ttlSeconds, Supplier<T> supplier) {
        Object cached = guard.call(() -> redisTemplate.opsForValue().get(key), () -> memory.get(key));
        if (cached != null) {
            return (T) cached;
        }
        T result = supplier.get();
        guard.run(() -> redisTemplate.opsForValue().set(key, result, ttlSeconds, TimeUnit.SECONDS), () -> { });
        return result;
    }
}

