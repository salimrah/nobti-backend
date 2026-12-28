package ma.nobti.identity.infrastructure.persistence;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.OtpChallenge;
import ma.nobti.identity.domain.repository.OtpChallengeRepository;
import ma.nobti.shared.infra.redis.RedisGuard;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Optional;

/**
 * Codes started while Redis is not available are kept in memory. Codes started before an outage cannot be
 * used during it; the user has to ask for a new one.
 */
@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisOtpChallengeRepository implements OtpChallengeRepository {

    private final RedisTemplate<String, Object> redis;
    private final RedisGuard guard;
    private final InMemoryOtpChallengeRepository memory = new InMemoryOtpChallengeRepository();

    private String key(String id) { return "otp:challenge:v2:" + id; }

    private String attemptsKey(String id) { return "otp:attempts:" + id; }

    @Override
    public void save(OtpChallenge challenge, Duration ttl) {
        guard.run(() -> redis.opsForValue().set(key(challenge.getId()), challenge, ttl),
                () -> memory.save(challenge, ttl));
    }

    @Override
    public Optional<OtpChallenge> find(String id) {
        return memory.find(id).or(() -> guard.call(
                () -> redis.opsForValue().get(key(id)) instanceof OtpChallenge challenge
                        ? Optional.of(challenge) : Optional.empty(),
                Optional::empty));
    }

    @Override
    public boolean delete(String id) {
        return memory.delete(id) || guard.call(() -> {
            redis.delete(attemptsKey(id));
            return Boolean.TRUE.equals(redis.delete(key(id)));
        }, () -> false);
    }

    @Override
    public int incrementAttempts(String id, Duration ttl) {
        if (memory.find(id).isPresent()) {
            return memory.incrementAttempts(id, ttl);
        }
        return guard.call(() -> {
            Long value = redis.opsForValue().increment(attemptsKey(id));
            redis.expire(attemptsKey(id), ttl);
            return value == null ? 0 : value.intValue();
        }, () -> Integer.MAX_VALUE); // Without a count, no guess may pass.
    }
}
