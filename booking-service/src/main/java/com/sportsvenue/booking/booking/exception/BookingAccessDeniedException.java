package com.sportsvenue.booking.booking.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class BookingAccessDeniedException extends BusinessException {

    public BookingAccessDeniedException(String message) {
        super(HttpStatus.FORBIDDEN, "BOOKING_FORBIDDEN", message);
    }
}
