package com.sportsvenue.common.auth.context;

import java.time.Instant;
import java.util.List;

/**
 * 当前请求的已认证用户上下文；由网关注入可信用户头并经下游认证过滤器解析后作为 principal
 * 存入 Spring Security 的 SecurityContextHolder，供业务 Controller 通过 {@link CurrentUser} 只读获取。
 * 不包含密码摘要、令牌原文等敏感字段。
 */
public record AuthenticatedUser(
        Long userId,
        String sessionId,
        String tokenId,
        List<String> roles,
        Long tokenVersion,
        Instant expiresAt
) {

    public AuthenticatedUser {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    /**
     * 判断当前已认证用户是否拥有目标角色中的任意一个。
     */
    public boolean hasAnyRole(String... requiredRoles) {
        if (requiredRoles == null || requiredRoles.length == 0) {
            return true;
        }
        for (String requiredRole : requiredRoles) {
            if (roles.contains(requiredRole)) {
                return true;
            }
        }
        return false;
    }
}
