package com.sportsvenue.venue.court.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场地不存在异常。
 */
public class CourtNotFoundException extends BusinessException {

    public CourtNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "COURT_NOT_FOUND", message);
    }
}
