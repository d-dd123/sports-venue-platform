package com.sportsvenue.venue.appeal.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class AppealServiceUnavailableException extends BusinessException {

    public AppealServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", message);
    }
}
