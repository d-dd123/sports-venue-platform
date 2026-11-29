package com.sportsvenue.venue.pricing.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 价格规则持久化暂不可用异常。
 */
public class PriceRuleServiceUnavailableException extends BusinessException {

    public PriceRuleServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "PRICE_RULE_SERVICE_UNAVAILABLE", message);
    }
}
