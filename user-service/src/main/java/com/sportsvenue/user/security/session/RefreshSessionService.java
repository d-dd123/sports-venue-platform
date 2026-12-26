package com.sportsvenue.user.security.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.user.security.dto.TokenPair;
import com.sportsvenue.user.security.jwt.IssuedAccessToken;
import com.sportsvenue.user.security.jwt.JwtProperties;
import com.sportsvenue.user.security.jwt.JwtTokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Redis 刷新会话管理服务：
 * 仅维护 auth:session:{sid} 与 auth:refresh:{refreshHash} 两类键，
 * 并通过 Redis Lua 脚本保证退出与刷新令牌轮换的原子性。
 */
@Service
public class RefreshSessionService {

    private static final Logger log =
            LoggerFactory.getLogger(RefreshSessionService.class);

    private static final String SESSION_KEY_PREFIX = "auth:session:";
    private static final String REFRESH_KEY_PREFIX = "auth:refresh:";

    private static final TypeReference<Map<String, String>> SESSION_MAP_TYPE =
            new TypeReference<>() {};

    /** 单 Key 原子删除当前会话并返回旧 refreshHash 的 Lua 脚本（兼容 Redis Cluster）。 */
    private static final DefaultRedisScript<String> REVOKE_CURRENT_SESSION_SCRIPT =
            loadStringScript("redis/revoke_current_session.lua");

    /** 单 Key 原子 CAS 轮换会话 refreshTokenHash 的 Lua 脚本（兼容 Redis Cluster）。 */
    private static final DefaultRedisScript<Long> ROTATE_REFRESH_SESSION_SCRIPT =
            loadLongScript("redis/rotate_refresh_session.lua");

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final JwtTokenService jwtTokenService;
    private final JwtProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshSessionService(
            StringRedisTemplate redis,
            ObjectMapper objectMapper,
            JwtTokenService jwtTokenService,
            JwtProperties properties,
            Clock applicationClock
    ) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.jwtTokenService = jwtTokenService;
        this.properties = properties;
        this.clock = applicationClock;
    }

    /**
     * 为登录或注册成功的账号创建全新独立会话（sid），签发访问令牌并写入 Redis 会话及刷新映射。
     */
    public CreatedRefreshSession create(
            Long userId,
            Long tokenVersion,
            List<String> roles
    ) {
        String sessionId = UUID.randomUUID().toString();
        String refreshToken = newRefreshToken();
        String refreshHash = sha256Base64Url(refreshToken);
        Duration ttl = properties.getRefreshTtl();
        Instant expiresAt = clock.instant().plus(ttl);

        IssuedAccessToken accessToken =
                jwtTokenService.issue(userId, tokenVersion, roles, sessionId);

        String sessionKey = sessionKey(sessionId);
        String refreshKey = refreshKey(refreshHash);

        try {
            String sessionJson = serializeSession(
                    sessionId,
                    userId,
                    tokenVersion,
                    refreshHash,
                    expiresAt.toEpochMilli()
            );

            // 仅写入 session 与 refresh 映射，且均携带绝对过期 TTL
            redis.opsForValue().set(sessionKey, sessionJson, ttl);
            redis.opsForValue().set(refreshKey, sessionId, ttl);
        } catch (RuntimeException | JsonProcessingException exception) {
            cleanupBestEffort(sessionId, refreshHash);
            log.error(
                    "写入刷新会话失败，sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
            throw new RefreshSessionUnavailableException();
        }

        TokenPair tokenPair = new TokenPair(
                "Bearer",
                accessToken.value(),
                properties.getAccessTtl().toSeconds(),
                refreshToken,
                ttl.toSeconds()
        );

        return new CreatedRefreshSession(
                sessionId,
                refreshHash,
                tokenPair
        );
    }

    /**
     * 当注册数据库事务未提交时，补偿清理已写入 Redis 的会话与刷新映射。
     */
    public void removeCreatedSession(CreatedRefreshSession created) {
        cleanupBestEffort(
                created.sessionId(),
                created.refreshTokenHash()
        );
    }

    /**
     * 检查指定 sid 的 Redis Session 是否仍然存在。
     * Redis 不可用时按 fail-closed 原则抛出 {@link RefreshSessionUnavailableException}。
     */
    public boolean sessionExists(String sessionId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(sessionKey(sessionId)));
        } catch (RuntimeException exception) {
            log.error(
                    "校验会话存在状态失败，sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
            throw new RefreshSessionUnavailableException();
        }
    }

    /**
     * 通过单 Key Redis Lua 脚本原子删除当前登录会话，再尽力清理对应的 refresh 反查索引（兼容 Redis Cluster）；
     * 若会话已不存在则幂等返回成功。Redis 不可用时按 fail-closed 抛出 503。
     */
    public void revokeCurrentSession(String sessionId) {
        final String revokedRefreshHash;
        try {
            revokedRefreshHash = redis.execute(
                    REVOKE_CURRENT_SESSION_SCRIPT,
                    List.of(sessionKey(sessionId))
            );
            if (revokedRefreshHash == null) {
                throw new IllegalStateException("撤销会话 Lua 脚本未返回结果");
            }
        } catch (RuntimeException exception) {
            // 不记录 Redis 异常详情或令牌原文，仅记录 sessionId 与异常类型
            log.error(
                    "撤销当前登录会话失败，sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
            throw new RefreshSessionUnavailableException();
        }
        if (!revokedRefreshHash.isBlank()) {
            deleteRefreshKeyBestEffort(sessionId, revokedRefreshHash);
        }
    }

    /**
     * 按客户端提交的明文 Refresh Token 查找对应的有效会话快照。
     * 仅当映射存在、会话存在、Hash 一致且未超过绝对过期时间时返回快照；
     * Redis 访问失败时按 fail-closed 抛出 503。
     */
    public Optional<RefreshSessionSnapshot> loadByRefreshToken(String refreshToken) {
        String refreshHash = sha256Base64Url(refreshToken);

        String sessionId;
        String sessionJson;
        try {
            sessionId = redis.opsForValue().get(refreshKey(refreshHash));
            if (sessionId == null || sessionId.isBlank()) {
                return Optional.empty();
            }
            sessionJson = redis.opsForValue().get(sessionKey(sessionId));
            if (sessionJson == null || sessionJson.isBlank()) {
                return Optional.empty();
            }
        } catch (RuntimeException exception) {
            log.error(
                    "读取刷新会话失败，错误类型={}",
                    exception.getClass().getSimpleName()
            );
            throw new RefreshSessionUnavailableException();
        }

        RefreshSessionSnapshot snapshot = parseSnapshot(sessionJson);
        if (snapshot == null
                || !sessionId.equals(snapshot.sessionId())
                || !refreshHash.equals(snapshot.refreshTokenHash())
                || snapshot.expiresAtEpochMs() <= clock.instant().toEpochMilli()) {
            return Optional.empty();
        }

        return Optional.of(snapshot);
    }

    /**
     * 在同一 sid 维度执行单 Key Redis Lua 原子 CAS 轮换（完全兼容 Redis Cluster）：
     * 1) 先用剩余有效期预写新 refresh 反查索引（此时新令牌未下发且权威会话仍指向旧 Hash，不影响并发安全）；
     * 2) 执行单 Key Lua CAS 原子校验并切换 {@code auth:session:{sid}} 中的 refreshTokenHash；
     * 3) CAS 成功则清理旧 refresh 反查索引，失败（并发退出或重复消费）则回滚清理预写的新索引并返回空。
     */
    public Optional<TokenPair> rotate(
            RefreshSessionSnapshot snapshot,
            Long currentTokenVersion,
            List<String> currentRoles
    ) {
        long nowEpochMs = clock.instant().toEpochMilli();
        long preRemainingTtlMs = snapshot.expiresAtEpochMs() - nowEpochMs;
        if (preRemainingTtlMs <= 0L) {
            cleanupBestEffort(snapshot.sessionId(), snapshot.refreshTokenHash());
            return Optional.empty();
        }

        String newRefreshToken = newRefreshToken();
        String newRefreshHash = sha256Base64Url(newRefreshToken);
        IssuedAccessToken accessToken = jwtTokenService.issue(
                snapshot.userId(),
                currentTokenVersion,
                currentRoles,
                snapshot.sessionId()
        );

        boolean newIndexWritten = false;
        try {
            String newSessionJson = serializeSession(
                    snapshot.sessionId(),
                    snapshot.userId(),
                    snapshot.tokenVersionAtIssue(),
                    newRefreshHash,
                    snapshot.expiresAtEpochMs()
            );

            redis.opsForValue().set(
                    refreshKey(newRefreshHash),
                    snapshot.sessionId(),
                    Duration.ofMillis(preRemainingTtlMs)
            );
            newIndexWritten = true;

            Long remainingTtlMs = redis.execute(
                    ROTATE_REFRESH_SESSION_SCRIPT,
                    List.of(sessionKey(snapshot.sessionId())),
                    snapshot.sessionId(),
                    snapshot.refreshTokenHash(),
                    newSessionJson,
                    String.valueOf(nowEpochMs)
            );
            if (remainingTtlMs == null) {
                throw new IllegalStateException("轮换会话 Lua 脚本未返回结果");
            }
            if (remainingTtlMs <= 0L) {
                deleteRefreshKeyBestEffort(snapshot.sessionId(), newRefreshHash);
                return Optional.empty();
            }

            deleteRefreshKeyBestEffort(snapshot.sessionId(), snapshot.refreshTokenHash());
            long remainingSeconds = Math.max(1L, remainingTtlMs / 1000L);
            return Optional.of(new TokenPair(
                    "Bearer",
                    accessToken.value(),
                    properties.getAccessTtl().toSeconds(),
                    newRefreshToken,
                    remainingSeconds
            ));
        } catch (RuntimeException | JsonProcessingException exception) {
            if (newIndexWritten) {
                deleteRefreshKeyBestEffort(snapshot.sessionId(), newRefreshHash);
            }
            log.error(
                    "轮换刷新会话失败，sessionId={}，错误类型={}",
                    snapshot.sessionId(),
                    exception.getClass().getSimpleName()
            );
            throw new RefreshSessionUnavailableException();
        }
    }

    private String serializeSession(
            String sessionId,
            Long userId,
            Long tokenVersionAtIssue,
            String refreshHash,
            long expiresAtEpochMs
    ) throws JsonProcessingException {
        Map<String, String> session = new LinkedHashMap<>();
        session.put("userId", userId.toString());
        session.put("tokenVersionAtIssue", tokenVersionAtIssue.toString());
        session.put("sessionId", sessionId);
        session.put("refreshTokenHash", refreshHash);
        session.put("expiresAtEpochMs", String.valueOf(expiresAtEpochMs));
        return objectMapper.writeValueAsString(session);
    }

    private RefreshSessionSnapshot parseSnapshot(String sessionJson) {
        try {
            Map<String, String> session = objectMapper.readValue(sessionJson, SESSION_MAP_TYPE);
            String sessionId = session.get("sessionId");
            String rawUserId = session.get("userId");
            String rawTokenVersion = session.get("tokenVersionAtIssue");
            String refreshTokenHash = session.get("refreshTokenHash");
            String rawExpiresAtEpochMs = session.get("expiresAtEpochMs");

            if (isBlank(sessionId)
                    || isBlank(rawUserId)
                    || isBlank(rawTokenVersion)
                    || isBlank(refreshTokenHash)
                    || isBlank(rawExpiresAtEpochMs)) {
                return null;
            }

            return new RefreshSessionSnapshot(
                    sessionId,
                    Long.parseLong(rawUserId),
                    Long.parseLong(rawTokenVersion),
                    refreshTokenHash,
                    Long.parseLong(rawExpiresAtEpochMs)
            );
        } catch (JsonProcessingException | NumberFormatException exception) {
            // 会话内容损坏时按无效会话处理，触发 401 重新登录
            return null;
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String newRefreshToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Base64Url(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256");
        }
    }

    private void cleanupBestEffort(String sessionId, String refreshHash) {
        try {
            redis.delete(sessionKey(sessionId));
            redis.delete(refreshKey(refreshHash));
        } catch (RuntimeException exception) {
            // 不记录 Redis 异常详情，避免连接命令或键值进入日志。
            log.warn(
                    "刷新会话补偿清理失败，sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
        }
    }

    private void deleteRefreshKeyBestEffort(String sessionId, String refreshHash) {
        try {
            redis.delete(refreshKey(refreshHash));
        } catch (RuntimeException exception) {
            log.warn(
                    "清理刷新令牌索引键失败（将依赖剩余 TTL 自动过期），sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
        }
    }

    private String sessionKey(String sessionId) {
        return SESSION_KEY_PREFIX + sessionId;
    }

    private String refreshKey(String refreshHash) {
        return REFRESH_KEY_PREFIX + refreshHash;
    }

    private static DefaultRedisScript<Long> loadLongScript(String location) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(location));
        script.setResultType(Long.class);
        return script;
    }

    private static DefaultRedisScript<String> loadStringScript(String location) {
        DefaultRedisScript<String> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(location));
        script.setResultType(String.class);
        return script;
    }
}
