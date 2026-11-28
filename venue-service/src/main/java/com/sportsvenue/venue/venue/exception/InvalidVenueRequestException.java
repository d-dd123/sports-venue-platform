package com.sportsvenue.venue.venue.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场馆请求参数业务校验异常。
 */
public class InvalidVenueRequestException extends BusinessException {

    public InvalidVenueRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
