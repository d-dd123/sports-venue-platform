package com.sportsvenue.user.role.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 所需全局角色字典项缺失或处于停用状态异常。
 */
public class RoleUnavailableException extends BusinessException {

    public RoleUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_STATE_UNAVAILABLE", "系统角色配置暂不可用");
    }
}
