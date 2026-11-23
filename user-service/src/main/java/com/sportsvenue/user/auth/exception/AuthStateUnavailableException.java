package com.sportsvenue.user.auth.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 认证依赖状态不可用异常（如数据库查询异常或账号缺失有效全局角色，按 fail-closed 拒绝签发令牌）。
 */
public class AuthStateUnavailableException extends BusinessException {

    public AuthStateUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_STATE_UNAVAILABLE", "认证服务暂时不可用");
    }
}
