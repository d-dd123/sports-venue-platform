package com.sportsvenue.user.membership.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 成员授权关联的用户账号或有效成员关系不存在异常。
 */
public class MerchantMembershipNotFoundException extends BusinessException {

    public MerchantMembershipNotFoundException(String code, String message) {
        super(HttpStatus.NOT_FOUND, code, message);
    }
}
