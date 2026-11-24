package com.sportsvenue.user.security.jwt;

import com.sportsvenue.user.shared.exception.BusinessException;
import org.springframework.http.HttpStatus;

/**
 * 访问令牌缺失、格式错误、签名非法或已过期异常，统一返回 401。
 */
public class InvalidAccessTokenException extends BusinessException {

    public InvalidAccessTokenException() {
        super(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "访问令牌无效或已过期");
    }
}
