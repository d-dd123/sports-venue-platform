package com.sportsvenue.venue.pricing.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 价格规则状态冲突或场馆强下架禁止写操作异常。
 */
public class PriceRuleStateConflictException extends BusinessException {

    public PriceRuleStateConflictException(String message) {
        super(HttpStatus.CONFLICT, "PRICE_RULE_STATE_CONFLICT", message);
    }
}
