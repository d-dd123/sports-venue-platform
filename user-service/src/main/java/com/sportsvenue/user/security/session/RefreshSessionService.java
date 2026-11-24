package com.sportsvenue.user.security.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.user.security.dto.TokenPair;
import com.sportsvenue.user.security.jwt.IssuedAccessToken;
import com.sportsvenue.user.security.jwt.JwtProperties;
import com.sportsvenue.user.security.jwt.JwtTokenService;
import com.sportsvenue.user.security.session.CreatedRefreshSession;
import com.sportsvenue.user.security.session.RefreshSessionUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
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
import java.util.UUID;

@Service
public class RefreshSessionService {

    private static final Logger log =
            LoggerFactory.getLogger(RefreshSessionService.class);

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
        String userSessionsKey = userSessionsKey(userId);

        try {
            Map<String, String> session = new LinkedHashMap<>();
            session.put("userId", userId.toString());
            session.put("tokenVersionAtIssue", tokenVersion.toString());
            session.put("sessionId", sessionId);
            session.put("refreshTokenHash", refreshHash);
            session.put("expiresAt", expiresAt.toString());
            session.put("revoked", "false");

            String sessionJson = objectMapper.writeValueAsString(session);

            // 两个凭据索引均用单条带 TTL 的 SET 写入，避免留下无过期时间的凭据键。
            redis.opsForValue().set(sessionKey, sessionJson, ttl);
            redis.opsForValue().set(refreshKey, sessionId, ttl);

            Long added = redis.opsForSet().add(userSessionsKey, sessionId);
            if (added == null) {
                throw new IllegalStateException("无法登记用户会话");
            }

            Boolean indexed = redis.expire(userSessionsKey, ttl);
            if (!Boolean.TRUE.equals(indexed)) {
                throw new IllegalStateException("无法设置用户会话索引期限");
            }
        } catch (RuntimeException | JsonProcessingException exception) {
            cleanupBestEffort(userId, sessionId, refreshHash);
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
                userId,
                sessionId,
                refreshHash,
                tokenPair
        );
    }

    public void removeCreatedSession(CreatedRefreshSession created) {
        cleanupBestEffort(
                created.userId(),
                created.sessionId(),
                created.refreshTokenHash()
        );
    }

    /**
     * 检查访问令牌所属会话（sid）或令牌本身（jti）是否已被显式撤销。
     * Redis 不可用时按 fail-closed 原则抛出 {@link RefreshSessionUnavailableException}，拒绝放行受保护请求。
     */
    public boolean isAccessTokenRevoked(String sessionId, String tokenId) {
        try {
            Boolean sessionRevoked = redis.hasKey(revokedSessionKey(sessionId));
            if (Boolean.TRUE.equals(sessionRevoked)) {
                return true;
            }
            Boolean tokenRevoked = redis.hasKey(revokedTokenKey(tokenId));
            return Boolean.TRUE.equals(tokenRevoked);
        } catch (RuntimeException exception) {
            log.error(
                    "校验令牌撤销状态失败，sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
            throw new RefreshSessionUnavailableException();
        }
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

    private void cleanupBestEffort(
            Long userId,
            String sessionId,
            String refreshHash
    ) {
        try {
            redis.delete(sessionKey(sessionId));
            redis.delete(refreshKey(refreshHash));
            redis.opsForSet().remove(userSessionsKey(userId), sessionId);
        } catch (RuntimeException exception) {
            // 不记录 Redis 异常详情，避免连接命令或键值进入日志。
            log.warn(
                    "刷新会话补偿清理失败，sessionId={}，错误类型={}",
                    sessionId,
                    exception.getClass().getSimpleName()
            );
        }
    }

    private String sessionKey(String sessionId) {
        return "auth:session:" + sessionId;
    }

    private String refreshKey(String refreshHash) {
        return "auth:refresh:" + refreshHash;
    }

    private String userSessionsKey(Long userId) {
        return "auth:user-sessions:" + userId;
    }

    /** 已退出或已撤销会话的拒绝键，TTL 至少覆盖该会话最近签发访问令牌的剩余有效期。 */
    private String revokedSessionKey(String sessionId) {
        return "auth:revoked:session:" + sessionId;
    }

    /** 单个被撤销访问令牌（jti）的拒绝键，TTL 覆盖其剩余有效期。 */
    private String revokedTokenKey(String tokenId) {
        return "auth:revoked:jti:" + tokenId;
    }
}