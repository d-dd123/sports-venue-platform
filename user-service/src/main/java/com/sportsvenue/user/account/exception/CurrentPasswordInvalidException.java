package com.sportsvenue.user.account.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 当前密码校验失败异常（用于更换手机号等高敏感自服务操作）。
 */
public class CurrentPasswordInvalidException extends BusinessException {

    public CurrentPasswordInvalidException() {
        super(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS", "当前密码错误");
    }
}
