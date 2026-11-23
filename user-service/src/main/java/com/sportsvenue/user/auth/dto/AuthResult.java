package com.sportsvenue.user.auth.dto;

import com.sportsvenue.user.account.dto.UserProfile;
import com.sportsvenue.user.security.dto.TokenPair;

/**
 * 认证成功响应体（注册与登录共用），对应 OpenAPI 的 AuthResult：
 * 包含当前用户基础资料与新签发的令牌对。
 */
public record AuthResult(
        UserProfile user,
        TokenPair tokens
) {
}
