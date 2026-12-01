package com.sportsvenue.booking.booking.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class BookingConflictException extends BusinessException {

    public BookingConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
