package com.sportsvenue.user.account.exception;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 读取账号资料时数据库依赖不可用，按 fail-closed 返回 503。
 */
public class AccountStateUnavailableException extends BusinessException {

    public AccountStateUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_STATE_UNAVAILABLE", "认证服务暂时不可用");
    }
}
