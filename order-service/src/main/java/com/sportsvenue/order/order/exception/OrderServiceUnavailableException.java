package com.sportsvenue.order.order.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class OrderServiceUnavailableException extends BusinessException {

    public OrderServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "ORDER_SERVICE_UNAVAILABLE", message);
    }
}
