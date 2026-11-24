package com.sportsvenue.user.security.jwt;

import java.time.Instant;
import java.util.List;

/**
 * 验签解析后的访问令牌载荷；仅表示 JWT 自身声明，仍需结合会话撤销标记和数据库权威状态校验。
 */
public record ParsedAccessToken(
        Long userId,
        String sessionId,
        String tokenId,
        List<String> roles,
        Long tokenVersion,
        Instant expiresAt
) {

    public ParsedAccessToken {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
