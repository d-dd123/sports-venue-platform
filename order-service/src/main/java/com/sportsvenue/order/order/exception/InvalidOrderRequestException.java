package com.sportsvenue.order.order.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class InvalidOrderRequestException extends BusinessException {

    public InvalidOrderRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "INVALID_ORDER_REQUEST", message);
    }
}
