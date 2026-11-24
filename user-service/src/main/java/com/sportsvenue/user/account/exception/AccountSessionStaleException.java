package com.sportsvenue.user.account.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 读取当前用户资料时检测到账号已不存在、已停用或令牌版本已失效，返回 401。
 */
public class AccountSessionStaleException extends BusinessException {

    public AccountSessionStaleException() {
        super(HttpStatus.UNAUTHORIZED, "AUTH_SESSION_STALE", "登录状态已失效，请重新登录");
    }
}
