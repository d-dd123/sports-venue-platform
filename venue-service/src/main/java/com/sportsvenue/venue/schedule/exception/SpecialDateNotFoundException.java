package com.sportsvenue.venue.schedule.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 特殊日期营业规则不存在异常。
 */
public class SpecialDateNotFoundException extends BusinessException {

    public SpecialDateNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "SPECIAL_DATE_NOT_FOUND", message);
    }
}
