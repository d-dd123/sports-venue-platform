package com.sportsvenue.user.auth.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 访问令牌对应的会话已撤销、账号已停用或 token_version 已过期异常，统一返回 401。
 */
public class AuthSessionStaleException extends BusinessException {

    public AuthSessionStaleException() {
        super(HttpStatus.UNAUTHORIZED, "AUTH_SESSION_STALE", "登录状态已失效，请重新登录");
    }
}
