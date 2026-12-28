package ma.nobti.identity.infrastructure;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.port.RevokedTokenStore;
import ma.nobti.shared.infra.redis.RedisGuard;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Remembers revoked tokens here as well, so that a Redis outage does not bring them back. Only tokens revoked
 * before a restart that happens during an outage are missed, until they expire.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RedisRevokedTokenStore implements RevokedTokenStore {

    private final StringRedisTemplate redis;
    private final RedisGuard guard;
    private final InMemoryRevokedTokenStore memory = new InMemoryRevokedTokenStore();

    @Override
    public void revoke(String jti, Duration ttl) {
        memory.revoke(jti, ttl);
        guard.run(() -> redis.opsForValue().set("revoked:" + jti, "true", ttl), () -> { });
    }

    @Override
    public boolean isRevoked(String jti) {
        return memory.isRevoked(jti)
                || guard.call(() -> Boolean.TRUE.equals(redis.hasKey("revoked:" + jti)), () -> false);
    }
}
