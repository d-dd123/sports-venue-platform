package com.sportsvenue.gateway.security.authz;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * 网关侧响应式用户授权快照缓存读取器（Key: {@code auth:authz:{userId}}）：
 * - 缓存命中且 JSON 合法时返回快照，免去穿透 user-service 与 MySQL；
 * - 未命中或快照损坏时返回 {@link Optional#empty()} 由调用方回源 user-service；
 * - Redis 连接或超时异常按 Fail-Closed 向上传播触发 503。
 */
@Component
public class ReactiveAuthorizationCache {

    private static final Logger log = LoggerFactory.getLogger(ReactiveAuthorizationCache.class);
    private static final String AUTHZ_KEY_PREFIX = "auth:authz:";

    private final ReactiveStringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ReactiveAuthorizationCache(
            ReactiveStringRedisTemplate redisTemplate,
            ObjectMapper objectMapper
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * 查询指定用户的共享 Redis 授权快照缓存。
     */
    public Mono<Optional<UserAuthorizationSnapshot>> findCached(Long userId) {
        if (userId == null) {
            return Mono.just(Optional.empty());
        }
        return redisTemplate.opsForValue()
                .get(AUTHZ_KEY_PREFIX + userId)
                .map(rawJson -> parseSnapshot(userId, rawJson))
                .defaultIfEmpty(Optional.empty());
    }

    private Optional<UserAuthorizationSnapshot> parseSnapshot(Long userId, String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return Optional.empty();
        }
        try {
            UserAuthorizationSnapshot snapshot = objectMapper.readValue(rawJson, UserAuthorizationSnapshot.class);
            if (snapshot == null
                    || snapshot.accountStatus() == null
                    || snapshot.tokenVersion() == null) {
                log.warn("共享 Redis 授权快照缺少关键字段，将回源 user-service 刷新，userId={}", userId);
                return Optional.empty();
            }
            return Optional.of(snapshot);
        } catch (JsonProcessingException exception) {
            log.warn("反序列化共享 Redis 授权快照失败，将回源 user-service 刷新，userId={}", userId);
            return Optional.empty();
        }
    }
}
