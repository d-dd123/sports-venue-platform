package com.sportsvenue.user.auth.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 登录凭据无效异常（手机号不存在或密码错误统一抛出，避免泄露注册状态）。
 */
public class InvalidCredentialsException extends BusinessException {

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS", "手机号或密码错误");
    }
}
