package com.sportsvenue.user.membership.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 商家成员关系绑定冲突或幂等键冲突异常。
 */
public class MerchantMembershipConflictException extends BusinessException {

    public MerchantMembershipConflictException(String message) {
        super(HttpStatus.CONFLICT, "MEMBERSHIP_CONFLICT", message);
    }
}
