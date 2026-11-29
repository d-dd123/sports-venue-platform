package com.sportsvenue.user.admin.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class AdminUserInvalidRequestException extends BusinessException {

    public AdminUserInvalidRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
