package ma.nobti.shared.infra.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ma.nobti.shared.infra.redis.RedisGuard;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisIdempotencyStore {

    private static final String KEY_PREFIX = "idempotency:";
    private static final String IN_PROGRESS = "in-progress";
    private static final Duration TTL = Duration.ofHours(24);
    /** Frees the key if the server stops in the middle of a request. Longer than any request takes. */
    private static final Duration RESERVATION_TTL = Duration.ofMinutes(2);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final RedisGuard guard;

    public RedisIdempotencyStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper, RedisGuard guard) {
        this.guard = guard;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /** @return false if the same request is running or has already succeeded */
    public boolean reserve(String key) {
        return call(() -> Boolean.TRUE.equals(redisTemplate.opsForValue()
                .setIfAbsent(KEY_PREFIX + key, IN_PROGRESS, RESERVATION_TTL)));
    }

    public void release(String key) {
        call(() -> redisTemplate.delete(KEY_PREFIX + key));
    }

    /** @return empty while the request is still running */
    public Optional<CachedResponse> find(String key) {
        String json = call(() -> redisTemplate.opsForValue().get(KEY_PREFIX + key));
        if (json == null || IN_PROGRESS.equals(json)) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, CachedResponse.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable stored response", e);
        }
    }

    public void save(String key, CachedResponse response) {
        try {
            String json = objectMapper.writeValueAsString(response);
            call(() -> {
                redisTemplate.opsForValue().set(KEY_PREFIX + key, json, TTL);
                return null;
            });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the response", e);
        }
    }

    /** @throws DataAccessResourceFailureException while Redis is not available */
    private <T> T call(Supplier<T> redis) {
        return guard.call(redis, () -> {
            throw new DataAccessResourceFailureException("Redis is not available");
        });
    }

    public record CachedResponse(int statusCode, String contentType, String location, byte[] body) {}
}
