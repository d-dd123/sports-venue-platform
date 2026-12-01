package com.sportsvenue.booking.booking.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class InvalidBookingRequestException extends BusinessException {

    public InvalidBookingRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "INVALID_BOOKING_REQUEST", message);
    }
}
