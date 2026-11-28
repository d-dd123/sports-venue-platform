package com.sportsvenue.venue.venue.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 场馆归属越权或商家主体无操作权限异常。
 */
public class VenueForbiddenException extends BusinessException {

    public VenueForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
