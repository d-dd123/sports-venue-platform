package com.sportsvenue.venue.court.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场地请求参数业务校验异常。
 */
public class InvalidCourtRequestException extends BusinessException {

    public InvalidCourtRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
