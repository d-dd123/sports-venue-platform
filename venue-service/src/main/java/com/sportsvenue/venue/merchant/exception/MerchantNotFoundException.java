package com.sportsvenue.venue.merchant.exception;

import com.sportsvenue.venue.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 商家主体或申请记录不存在异常。
 */
public class MerchantNotFoundException extends BusinessException {

    public MerchantNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "MERCHANT_NOT_FOUND", message);
    }
}
