package com.sportsvenue.user.account.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 修改密码时新密码与当前密码相同异常。
 */
public class PasswordUnchangedException extends BusinessException {

    public PasswordUnchangedException() {
        super(HttpStatus.BAD_REQUEST, "USER_PASSWORD_UNCHANGED", "新密码不能与当前密码相同");
    }
}
