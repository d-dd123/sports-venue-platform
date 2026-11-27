package com.sportsvenue.venue.merchant.exception;

import com.sportsvenue.venue.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 商家状态流转冲突或重复申请冲突异常。
 */
public class MerchantStateConflictException extends BusinessException {

    public MerchantStateConflictException(String message) {
        super(HttpStatus.CONFLICT, "MERCHANT_STATE_CONFLICT", message);
    }
}
