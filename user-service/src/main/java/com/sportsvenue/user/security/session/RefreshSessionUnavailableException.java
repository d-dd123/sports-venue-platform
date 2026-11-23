package com.sportsvenue.user.security.session;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * Redis 刷新会话读写失败异常，按 fail-closed 返回 503。
 */
public class RefreshSessionUnavailableException extends BusinessException {

    public RefreshSessionUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_STATE_UNAVAILABLE", "认证服务暂时不可用");
    }
}
