package com.sportsvenue.user.security.authz;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 用户权威授权快照共享 Redis 缓存服务（Key: {@code auth:authz:{userId}}）：
 * 1) 供网关侧只读命中，避免全站受保护请求串行穿透 user-service 与 MySQL；
 * 2) 写入时通过单 Key Lua 原子校验 tokenVersion，拒绝并发旧快照覆盖新版本；
 * 3) 所有账号状态、角色与 token_version 变更点在事务提交后主动 DEL，确保停用/改密/撤权实时生效。
 */
@Service
public class AuthorizationSnapshotCacheService {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationSnapshotCacheService.class);
    private static final String AUTHZ_KEY_PREFIX = "auth:authz:";
    private static final long BASE_TTL_SECONDS = 300L;
    private static final long TTL_JITTER_SECONDS = 30L;

    /**
     * 单 Key 原子写入：仅当缓存不存在，或新快照的 tokenVersion >= 已缓存 tokenVersion 时写入并刷新 TTL。
     */
    private static final DefaultRedisScript<Long> PUT_IF_NEWER_SCRIPT = buildPutIfNewerScript();

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public AuthorizationSnapshotCacheService(
            StringRedisTemplate redis,
            ObjectMapper objectMapper
    ) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    /**
     * 尽力将最新授权快照写入共享 Redis（失败仅告警，不影响正常查询返回）。
     */
    public void putIfNewer(
            Long userId,
            String accountStatus,
            List<String> roles,
            Long tokenVersion
    ) {
        if (userId == null || accountStatus == null || tokenVersion == null) {
            return;
        }
        String payload = serializeSnapshot(userId, accountStatus, roles, tokenVersion);
        if (payload == null) {
            return;
        }
        long ttlSeconds = BASE_TTL_SECONDS
                + ThreadLocalRandom.current().nextLong(-TTL_JITTER_SECONDS, TTL_JITTER_SECONDS + 1L);
        try {
            redis.execute(
                    PUT_IF_NEWER_SCRIPT,
                    List.of(cacheKey(userId)),
                    payload,
                    tokenVersion.toString(),
                    Long.toString(ttlSeconds)
            );
        } catch (RuntimeException exception) {
            log.warn("写入用户授权快照缓存失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
        }
    }

    /**
     * 在当前事务提交后主动删除授权快照缓存；若当前无活跃事务则立即删除。
     */
    public void evictAfterCommit(Long userId) {
        if (userId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            evictNowBestEffort(userId);
                        }
                    }
            );
            return;
        }
        evictNowBestEffort(userId);
    }

    private void evictNowBestEffort(Long userId) {
        try {
            redis.delete(cacheKey(userId));
        } catch (RuntimeException exception) {
            log.warn("主动失效用户授权快照缓存失败（将由短 TTL 兜底），userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
        }
    }

    private String serializeSnapshot(
            Long userId,
            String accountStatus,
            List<String> roles,
            Long tokenVersion
    ) {
        Map<String, Object> snapshot = new LinkedHashMap<>(4);
        snapshot.put("userId", userId.toString());
        snapshot.put("accountStatus", accountStatus);
        snapshot.put("roles", roles == null ? List.of() : roles);
        snapshot.put("tokenVersion", tokenVersion);
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException exception) {
            log.warn("序列化用户授权快照缓存失败，userId={}", userId, exception);
            return null;
        }
    }

    private String cacheKey(Long userId) {
        return AUTHZ_KEY_PREFIX + userId;
    }

    private static DefaultRedisScript<Long> buildPutIfNewerScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setResultType(Long.class);
        script.setScriptText("""
                local existing = redis.call('GET', KEYS[1])
                if existing then
                    local curVer = tonumber(string.match(existing, '"tokenVersion":(%d+)'))
                    local newVer = tonumber(ARGV[2])
                    if curVer and newVer and newVer < curVer then
                        return 0
                    end
                end
                redis.call('SET', KEYS[1], ARGV[1], 'EX', tonumber(ARGV[3]))
                return 1
                """);
        return script;
    }
}
