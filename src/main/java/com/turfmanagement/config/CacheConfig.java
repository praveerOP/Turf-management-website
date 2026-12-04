package com.turfmanagement.config;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turfmanagement.shop.EquipmentResponse;
import com.turfmanagement.turf.TurfResponse;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.util.List;

/**
 * Read-through Redis cache for the catalog (turfs, equipment): read on every page view,
 * changed rarely. Each cache gets a typed JSON serializer so values are readable in redis-cli
 * and carry no Java class names.
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    public static final String TURFS = "turfs";
    public static final String EQUIPMENT = "equipment";

    @Bean
    public RedisCacheManagerBuilderCustomizer cacheCustomizer(ObjectMapper objectMapper, AppProperties props) {
        return builder -> builder
                .transactionAware() // evictions inside a transaction run only after it commits
                .withCacheConfiguration(TURFS, config(objectMapper, props, TurfResponse.class))
                .withCacheConfiguration(EQUIPMENT, config(objectMapper, props, EquipmentResponse.class));
    }

    private static RedisCacheConfiguration config(ObjectMapper mapper, AppProperties props, Class<?> element) {
        JavaType listType = mapper.getTypeFactory().constructCollectionType(List.class, element);
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(props.cacheTtl())
                .prefixCacheNameWith("cache:")
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(new Jackson2JsonRedisSerializer<>(mapper, listType)));
    }

    /** If Redis is down, log and fall through to Postgres instead of failing the request. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}
