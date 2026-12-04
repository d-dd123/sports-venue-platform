package com.sportsvenue.venue.appeal.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class AppealStateConflictException extends BusinessException {

    public AppealStateConflictException(String message) {
        super(HttpStatus.CONFLICT, "APPEAL_STATE_CONFLICT", message);
    }
}
