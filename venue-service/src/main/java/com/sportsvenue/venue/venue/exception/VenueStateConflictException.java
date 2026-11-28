package com.sportsvenue.venue.venue.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场馆状态流转冲突或并发版本冲突异常。
 */
public class VenueStateConflictException extends BusinessException {

    public VenueStateConflictException(String message) {
        super(HttpStatus.CONFLICT, "VENUE_STATE_CONFLICT", message);
    }
}
