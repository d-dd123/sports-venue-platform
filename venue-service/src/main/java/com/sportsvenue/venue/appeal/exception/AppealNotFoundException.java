package com.sportsvenue.venue.appeal.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class AppealNotFoundException extends BusinessException {

    public AppealNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "APPEAL_NOT_FOUND", message);
    }
}
