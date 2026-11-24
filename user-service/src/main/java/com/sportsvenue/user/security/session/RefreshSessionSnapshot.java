package com.sportsvenue.user.security.session;

/**
 * Redis 中保存的刷新会话快照；用于在刷新令牌时校验会话状态、token_version 与绝对过期时间。
 */
public record RefreshSessionSnapshot(
        String sessionId,
        Long userId,
        Long tokenVersionAtIssue,
        String refreshTokenHash,
        long expiresAtEpochMs
) {
}
