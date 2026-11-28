package com.sportsvenue.venue.court.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场地状态冲突、编码唯一冲突或场馆强下架禁止写操作异常。
 */
public class CourtStateConflictException extends BusinessException {

    public CourtStateConflictException(String message) {
        super(HttpStatus.CONFLICT, "COURT_STATE_CONFLICT", message);
    }
}
