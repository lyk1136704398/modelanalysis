package com.modelanalysis.cache;

import com.modelanalysis.config.CacheProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 通用 Redis 缓存服务封装。
 *
 * 启动时执行 ping 探活，失败 fail-fast。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CacheService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final CacheProperties cacheProperties;

    @PostConstruct
    public void selfCheck() {
        try {
            String pong = redisTemplate.getConnectionFactory()
                    .getConnection().ping();
            log.info("[CacheService] redis ping = {}", pong);
        } catch (Exception e) {
            log.error("[CacheService] redis ping failed", e);
            throw new IllegalStateException("Redis is not available", e);
        }
    }

    public void set(String key, Object value) {
        redisTemplate.opsForValue().set(key, value, cacheProperties.getDefaultTtlSeconds(), TimeUnit.SECONDS);
    }

    public void set(String key, Object value, Duration ttl) {
        redisTemplate.opsForValue().set(key, value, ttl);
    }

    @SuppressWarnings("unchecked")
    public <T> T get(String key, Class<T> type) {
        Object v = redisTemplate.opsForValue().get(key);
        if (v == null) {
            return null;
        }
        if (type.isInstance(v)) {
            return (T) v;
        }
        return null;
    }

    public Boolean delete(String key) {
        return redisTemplate.delete(key);
    }

    public Long delete(Set<String> keys) {
        return redisTemplate.delete(keys);
    }

    public Boolean expire(String key, Duration ttl) {
        return redisTemplate.expire(key, ttl);
    }

    public Boolean hasKey(String key) {
        return redisTemplate.hasKey(key);
    }

    public void publish(String channel, Object payload) {
        redisTemplate.convertAndSend(channel, payload);
    }
}
