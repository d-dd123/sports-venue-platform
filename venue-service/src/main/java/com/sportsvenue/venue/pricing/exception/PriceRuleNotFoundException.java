package com.sportsvenue.venue.pricing.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 价格规则不存在异常。
 */
public class PriceRuleNotFoundException extends BusinessException {

    public PriceRuleNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "PRICE_RULE_NOT_FOUND", message);
    }
}
