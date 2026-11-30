package com.sportsvenue.order.order.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class OrderAccessDeniedException extends BusinessException {

    public OrderAccessDeniedException(String message) {
        super(HttpStatus.FORBIDDEN, "ORDER_FORBIDDEN", message);
    }
}
