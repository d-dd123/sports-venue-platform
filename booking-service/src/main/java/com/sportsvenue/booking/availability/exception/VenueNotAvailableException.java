package com.sportsvenue.booking.availability.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class VenueNotAvailableException extends BusinessException {

    public VenueNotAvailableException(String message) {
        super(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", message);
    }
}
