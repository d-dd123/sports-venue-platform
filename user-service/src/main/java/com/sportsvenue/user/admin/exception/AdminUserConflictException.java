package com.sportsvenue.user.admin.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class AdminUserConflictException extends BusinessException {

    public AdminUserConflictException(String message) {
        super(HttpStatus.CONFLICT, "STATE_CONFLICT", message);
    }
}
