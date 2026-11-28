package com.sportsvenue.venue.schedule.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 排期状态冲突或场馆强下架禁止写操作异常。
 */
public class ScheduleStateConflictException extends BusinessException {

    public ScheduleStateConflictException(String message) {
        super(HttpStatus.CONFLICT, "SCHEDULE_STATE_CONFLICT", message);
    }
}
