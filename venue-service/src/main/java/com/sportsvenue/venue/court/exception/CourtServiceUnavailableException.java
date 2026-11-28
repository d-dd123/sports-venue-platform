package com.sportsvenue.venue.court.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场地持久化暂不可用异常。
 */
public class CourtServiceUnavailableException extends BusinessException {

    public CourtServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "COURT_SERVICE_UNAVAILABLE", message);
    }
}
