package com.sportsvenue.user.account.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 手机号已被其他账号占用（注册或修改手机号时命中唯一约束）。
 */
public class PhoneAlreadyRegisteredException extends BusinessException {

    public PhoneAlreadyRegisteredException() {
        super(HttpStatus.CONFLICT, "USER_PHONE_TAKEN", "手机号已注册");
    }
}
