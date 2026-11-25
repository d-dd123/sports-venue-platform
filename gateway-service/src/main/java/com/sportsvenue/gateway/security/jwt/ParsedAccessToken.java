package com.sportsvenue.gateway.security.jwt;

import java.time.Instant;
import java.util.List;

/**
 * 网关验签解析后的访问令牌载荷。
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
