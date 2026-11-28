package com.sportsvenue.venue.venue.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场馆持久化或下游服务暂不可用异常。
 */
public class VenueServiceUnavailableException extends BusinessException {

    public VenueServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "VENUE_SERVICE_UNAVAILABLE", message);
    }
}
