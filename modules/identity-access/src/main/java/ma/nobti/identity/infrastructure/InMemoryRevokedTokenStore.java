package ma.nobti.identity.infrastructure;

import com.github.benmanes.caffeine.cache.Caffeine;
import ma.nobti.identity.domain.port.RevokedTokenStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryRevokedTokenStore implements RevokedTokenStore {

    private final Map<String, Instant> revoked = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(Duration.ofMinutes(1440)).<String, Instant>build().asMap();

    @Override
    public void revoke(String jti, Duration ttl) {
        revoked.put(jti, Instant.now().plus(ttl));
    }

    @Override
    public boolean isRevoked(String jti) {
        Instant expiry = revoked.get(jti);
        if (expiry == null) return false;
        if (Instant.now().isAfter(expiry)) {
            revoked.remove(jti);
            return false;
        }
        return true;
    }
}
