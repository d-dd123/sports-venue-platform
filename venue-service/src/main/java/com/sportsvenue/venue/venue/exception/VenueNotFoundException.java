package com.sportsvenue.venue.venue.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场馆不存在异常。
 */
public class VenueNotFoundException extends BusinessException {

    public VenueNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "VENUE_NOT_FOUND", message);
    }
}
