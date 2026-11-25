package com.sportsvenue.gateway.security.jwt;

/**
 * 访问令牌缺失、格式错误、签名非法或已过期异常。
 */
public class InvalidAccessTokenException extends RuntimeException {

    public InvalidAccessTokenException() {
        super("访问令牌无效或已过期");
    }
}
