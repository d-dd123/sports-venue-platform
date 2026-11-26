package com.sportsvenue.user.auth.dto;

import java.util.List;

/**
 * 内部授权状态响应模型，对应 OpenAPI 的 AuthorizationResult.data。
 */
public record UserAuthorizationState(
        String userId,
        String accountStatus,
        List<String> roles,
        Long tokenVersion
) {

    public UserAuthorizationState {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
