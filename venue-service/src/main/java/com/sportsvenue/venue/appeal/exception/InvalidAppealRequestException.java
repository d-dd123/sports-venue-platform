package com.sportsvenue.venue.appeal.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class InvalidAppealRequestException extends BusinessException {

    public InvalidAppealRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
