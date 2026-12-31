package ma.nobti.identity.infra.ratelimit;

import com.github.benmanes.caffeine.cache.Caffeine;
import ma.nobti.identity.domain.service.RateLimiterService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Service
@ConditionalOnProperty(name = "redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryRateLimiterService implements RateLimiterService {

    private final Map<String, Window> windows = Caffeine.newBuilder()
            .maximumSize(100_000).expireAfterWrite(Duration.ofMinutes(60)).<String, Window>build().asMap();

    private final long maxRequests;

    private final long windowMinutes;

    public InMemoryRateLimiterService(@Value("${otp.rate.limit.max-requests:5}") long maxRequests,
                                      @Value("${otp.rate.limit.window-minutes:1}") long windowMinutes) {
        this.maxRequests = maxRequests;
        this.windowMinutes = windowMinutes;
    }

    @Override
    public boolean tryConsume(String key, long tokens) {
        return tryConsume(key, tokens, maxRequests);
    }

    @Override
    public boolean tryConsume(String key, long tokens, long maxRequests) {
        return tryConsume(key, tokens, maxRequests, windowMinutes);
    }

    @Override
    public boolean tryConsumeHourly(String key, long maxRequests) {
        return tryConsume(key, 1, maxRequests, 60);
    }

    private boolean tryConsume(String key, long tokens, long maxRequests, long windowMinutes) {
        long now = System.currentTimeMillis();
        long windowMs = windowMinutes * 60_000;
        // Always record the consumption, then compare. (The previous version kept the old count when
        // over the limit, so `count <= maxRequests` was always true — a no-op limiter.)
        return windows.compute(key, (k, w) -> {
            if (w == null || now - w.start > windowMs) {
                return new Window(now, tokens);
            }
            return new Window(w.start, w.count + tokens);
        }).count <= maxRequests;
    }

    private record Window(long start, long count) {}
}
