package com.sportsvenue.user.admin.dto;

import com.sportsvenue.user.account.entity.UserAccountEntity;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 平台管理用户摘要视图，对应 OpenAPI 的 UserAdmin。
 */
public record UserAdmin(
        String userId,
        String phone,
        String nickname,
        String accountStatus,
        List<String> roles,
        Instant createdAt
) {

    public static UserAdmin from(UserAccountEntity account, List<String> roles) {
        return new UserAdmin(
                account.getUserId().toString(),
                account.getPhone(),
                account.getNickname(),
                account.getAccountStatus(),
                List.copyOf(roles),
                account.getCreatedAt() == null ? null : account.getCreatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
