package com.sportsvenue.booking.availability.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class BookingServiceUnavailableException extends BusinessException {

    public BookingServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "BOOKING_SERVICE_UNAVAILABLE", message);
    }
}
