package com.sportsvenue.user.auth.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 账号已停用异常（仅在密码校验通过后抛出，防止未认证请求探测停用状态）。
 */
public class AccountDisabledException extends BusinessException {

    public AccountDisabledException() {
        super(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "账号已停用");
    }
}
