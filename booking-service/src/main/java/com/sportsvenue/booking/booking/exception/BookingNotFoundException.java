package com.sportsvenue.booking.booking.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class BookingNotFoundException extends BusinessException {

    public BookingNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND", message);
    }
}
