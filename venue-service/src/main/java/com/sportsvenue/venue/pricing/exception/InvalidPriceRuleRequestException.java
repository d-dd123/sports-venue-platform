package com.sportsvenue.venue.pricing.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 价格规则请求参数业务校验异常。
 */
public class InvalidPriceRuleRequestException extends BusinessException {

    public InvalidPriceRuleRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
