package com.sportsvenue.venue.schedule.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 营业排期持久化暂不可用异常。
 */
public class ScheduleServiceUnavailableException extends BusinessException {

    public ScheduleServiceUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "SCHEDULE_SERVICE_UNAVAILABLE", message);
    }
}
