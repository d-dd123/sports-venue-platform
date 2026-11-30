package com.sportsvenue.booking.availability.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class InvalidAvailabilityRequestException extends BusinessException {

    public InvalidAvailabilityRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
