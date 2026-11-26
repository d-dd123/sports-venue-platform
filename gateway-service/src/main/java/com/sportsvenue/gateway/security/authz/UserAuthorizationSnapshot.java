package com.sportsvenue.gateway.security.authz;

import java.util.List;

/**
 * 网关从 user-service 内部接口拉取的用户权威授权快照。
 */
public record UserAuthorizationSnapshot(
        String userId,
        String accountStatus,
        List<String> roles,
        Long tokenVersion
) {

    public UserAuthorizationSnapshot {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
