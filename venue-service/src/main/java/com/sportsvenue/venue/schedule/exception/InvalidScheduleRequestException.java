package com.sportsvenue.venue.schedule.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 营业排期或特殊日期参数业务校验异常。
 */
public class InvalidScheduleRequestException extends BusinessException {

    public InvalidScheduleRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
