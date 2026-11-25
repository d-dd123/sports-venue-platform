package com.sportsvenue.gateway.security.session;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * 网关侧响应式 Redis 会话存在性校验器。
 * 仅只读查询 {@code auth:session:{sid}} 是否存在；Redis 异常时按 Fail-Closed 语义向上传播错误。
 */
@Component
public class ReactiveSessionChecker {

    private static final String SESSION_KEY_PREFIX = "auth:session:";

    private final ReactiveStringRedisTemplate redisTemplate;

    public ReactiveSessionChecker(ReactiveStringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 检查指定 sid 对应的登录会话是否仍然存在。
     */
    public Mono<Boolean> sessionExists(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Mono.just(false);
        }
        return redisTemplate.hasKey(SESSION_KEY_PREFIX + sessionId)
                .map(Boolean.TRUE::equals)
                .defaultIfEmpty(false);
    }
}
