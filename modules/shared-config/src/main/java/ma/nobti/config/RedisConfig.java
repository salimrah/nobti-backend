package ma.nobti.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.lettuce.core.ClientOptions;
import ma.nobti.shared.infra.redis.RedisGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.LettuceClientOptionsBuilderCustomizer;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.support.NoOpCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

@Configuration
@EnableCaching
public class RedisConfig implements CachingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(RedisConfig.class);

    private final ObjectProvider<RedisGuard> guard;

    public RedisConfig(ObjectProvider<RedisGuard> guard) {
        this.guard = guard;
    }

    /** By default, commands wait for the connection to come back. */
    @Bean
    public LettuceClientOptionsBuilderCustomizer failFastWhenDisconnected() {
        return options -> options.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }

    /** A cache that fails is skipped: the method behind it reads from the database. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                failed(e, cache);
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                failed(e, cache);
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                failed(e, cache);
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                failed(e, cache);
            }

            private void failed(RuntimeException e, Cache cache) {
                log.warn("Cache {} failed: {}", cache.getName(), e.getMessage());
                guard.ifAvailable(redis -> redis.recordFailure(e));
            }
        };
    }

    @Bean
    @ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    @Bean
    @ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new GenericJackson2JsonRedisSerializer(redisObjectMapper()));
        return template;
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
    public CacheManager redisCacheManager(RedisConnectionFactory connectionFactory, RedisGuard redis) {
        var serializer = new GenericJackson2JsonRedisSerializer(redisObjectMapper());

        Map<String, RedisCacheConfiguration> cacheConfigurations = new HashMap<>();
        cacheConfigurations.put("providers", defaultCacheConfig(serializer, Duration.ofMinutes(10)));
        // Short, because it says whether the provider is open now.
        cacheConfigurations.put("providerDetails", defaultCacheConfig(serializer, Duration.ofMinutes(1)));
        cacheConfigurations.put("queueStatus", defaultCacheConfig(serializer, Duration.ofSeconds(30)));
        cacheConfigurations.put("services", defaultCacheConfig(serializer, Duration.ofMinutes(5)));
        cacheConfigurations.put("ratings", defaultCacheConfig(serializer, Duration.ofMinutes(5)));
        cacheConfigurations.put("otpTemplates", defaultCacheConfig(serializer, Duration.ofHours(1)));

        RedisCacheManager redisCacheManager = RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultCacheConfig(serializer, Duration.ofMinutes(5)))
                .withInitialCacheConfigurations(cacheConfigurations)
                .build();
        redisCacheManager.afterPropertiesSet();

        // Entries that changed during an outage could not be removed.
        redis.onRecovery(() -> redisCacheManager.getCacheNames().forEach(name -> {
            try {
                redisCacheManager.getCache(name).clear();
            } catch (RuntimeException e) {
                log.warn("Could not clear cache {} after the outage: {}", name, e.getMessage());
            }
        }));
        return new CacheManager() {
            @Override
            public Cache getCache(String name) {
                return redis.isDown() ? new NoOpCache(name) : redisCacheManager.getCache(name);
            }

            @Override
            public Collection<String> getCacheNames() {
                return redisCacheManager.getCacheNames();
            }
        };
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "redis.enabled", havingValue = "false", matchIfMissing = true)
    public CacheManager caffeineCacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager();
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(500)
                .expireAfterWrite(Duration.ofMinutes(2)));
        cacheManager.setCacheNames(Set.of(
                "providers", "providerDetails", "queueStatus", "services", "ratings", "otpTemplates"
        ));
        return cacheManager;
    }

    private ObjectMapper redisObjectMapper() {
        var ptv = BasicPolymorphicTypeValidator.builder()
                .allowIfBaseType(Object.class)
                .build();
        var mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        // EVERYTHING (not NON_FINAL): records and immutable lists are final, so NON_FINAL omitted
        // their type id and the cache could not deserialize its own output.
        mapper.activateDefaultTyping(ptv, ObjectMapper.DefaultTyping.EVERYTHING);
        return mapper;
    }

    private RedisCacheConfiguration defaultCacheConfig(GenericJackson2JsonRedisSerializer serializer, Duration ttl) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                // Entries name their Java classes. Change the number when cached classes move or change.
                .prefixCacheNameWith("v2:")
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer))
                .disableCachingNullValues();
    }
}
