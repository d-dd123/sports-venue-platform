package com.sportsvenue.user.admin.exception;

import com.sportsvenue.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class AdminUserServiceUnavailableException extends BusinessException {

    public AdminUserServiceUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_STATE_UNAVAILABLE", "用户管理服务暂不可用，请稍后重试");
    }
}
