package com.sportsvenue.common.auth.support;

import com.sportsvenue.common.response.ApiResult;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Spring Security 方法级鉴权异常处理器（高于通用 {@code ApiExceptionHandler} 优先级）：
 * 防止 {@code @PreAuthorize} 抛出的 {@link AccessDeniedException}（含 {@code AuthorizationDeniedException}）
 * 被通用兜底异常处理器吞为 HTTP 500。
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityApiExceptionHandler implements Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResult<Void>> handleAccessDenied(AccessDeniedException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResult.failure(
                        "FORBIDDEN",
                        "当前账号无权访问该资源"
                ));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResult<Void>> handleAuthentication(AuthenticationException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResult.failure(
                        "AUTH_INVALID_TOKEN",
                        "访问令牌无效或已过期"
                ));
    }
}
