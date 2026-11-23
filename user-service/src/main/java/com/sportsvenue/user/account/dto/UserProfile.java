package com.sportsvenue.user.account.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.sportsvenue.user.account.entity.UserAccountEntity;

import java.util.List;

/**
 * 用户公开资料响应模型，对应 OpenAPI 的 UserProfile。
 * userId 按十进制字符串序列化，避免 64 位整数在前端 JS 中丢失精度。
 */
public record UserProfile(
        @JsonSerialize(using = ToStringSerializer.class)
        Long userId,
        String phone,
        String nickname,
        String accountStatus,
        List<String> roles
) {

    public UserProfile {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    /**
     * 由账号实体和当前生效的全局角色构造公开资料；不暴露密码摘要、token_version 等内部字段。
     */
    public static UserProfile from(UserAccountEntity account, List<String> roles) {
        return new UserProfile(
                account.getUserId(),
                account.getPhone(),
                account.getNickname(),
                account.getAccountStatus(),
                roles
        );
    }
}
