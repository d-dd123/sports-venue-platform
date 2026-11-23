package com.sportsvenue.user.shared.exception;

import org.springframework.http.HttpStatus;

/**
 * 可预期业务异常基类：携带 HTTP 状态、稳定业务码和可直接返回给调用方的提示信息。
 * 子类只描述“发生了什么”，由全局异常处理器统一转换为 {@code ApiResult} 失败响应。
 * message 会原样返回给客户端，不得包含密码、令牌、SQL 等敏感信息。
 */
public abstract class BusinessException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected BusinessException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
