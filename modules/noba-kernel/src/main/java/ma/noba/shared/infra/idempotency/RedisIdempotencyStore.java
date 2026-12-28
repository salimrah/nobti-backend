package ma.noba.shared.infra.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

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

    public RedisIdempotencyStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /** @return false if the same request is running or has already succeeded */
    public boolean reserve(String key) {
        return Boolean.TRUE.equals(redisTemplate.opsForValue()
                .setIfAbsent(KEY_PREFIX + key, IN_PROGRESS, RESERVATION_TTL));
    }

    public void release(String key) {
        redisTemplate.delete(KEY_PREFIX + key);
    }

    /** @return empty while the request is still running */
    public Optional<CachedResponse> find(String key) {
        String json = redisTemplate.opsForValue().get(KEY_PREFIX + key);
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
            redisTemplate.opsForValue().set(KEY_PREFIX + key, objectMapper.writeValueAsString(response), TTL);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the response", e);
        }
    }

    public record CachedResponse(int statusCode, String contentType, String location, byte[] body) {}
}
