package ma.nobti.config;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/** Removes cache entries from outside the cached methods. */
@Component
@RequiredArgsConstructor
public class CacheInvalidator {

    private static final Logger log = LoggerFactory.getLogger(CacheInvalidator.class);

    private final CacheManager caches;

    public void evict(String cacheName, String key) {
        change(cacheName, cache -> cache.evict(key));
    }

    public void evictAll(String cacheName) {
        change(cacheName, Cache::clear);
    }

    private void change(String cacheName, Consumer<Cache> change) {
        Cache cache = caches.getCache(cacheName);
        if (cache == null) {
            return;
        }
        try {
            change.accept(cache);
        } catch (RuntimeException e) {
            log.warn("Could not invalidate cache {}: {}", cacheName, e.getMessage());
        }
    }
}
