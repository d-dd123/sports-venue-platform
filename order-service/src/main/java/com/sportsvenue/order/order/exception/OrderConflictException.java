package com.sportsvenue.order.order.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class OrderConflictException extends BusinessException {

    public OrderConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
