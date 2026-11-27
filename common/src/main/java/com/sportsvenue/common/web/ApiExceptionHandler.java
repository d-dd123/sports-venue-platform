package com.sportsvenue.common.web;

import com.sportsvenue.common.exception.BusinessException;
import com.sportsvenue.common.response.ApiResult;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

/**
 * Servlet 微服务共用的全局异常处理器：
 * 统一将请求校验异常、格式错误与 {@link BusinessException} 转换为 {@link ApiResult} 失败响应。
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log =
            LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResult<Void>> handleValidation(
            MethodArgumentNotValidException exception
    ) {
        List<ApiResult.FieldError> details = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::toFieldError)
                .toList();

        return ResponseEntity.badRequest()
                .body(ApiResult.failure(
                        "VALIDATION_ERROR",
                        "请求参数校验失败",
                        details
                ));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResult<Void>> handleConstraintViolation(
            ConstraintViolationException exception
    ) {
        List<ApiResult.FieldError> details = exception.getConstraintViolations()
                .stream()
                .map(violation -> new ApiResult.FieldError(
                        violation.getPropertyPath().toString(),
                        "VALIDATION_ERROR",
                        violation.getMessage()
                ))
                .toList();

        return ResponseEntity.badRequest()
                .body(ApiResult.failure(
                        "VALIDATION_ERROR",
                        "请求参数校验失败",
                        details
                ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResult<Void>> handleUnreadableRequest() {
        return ResponseEntity.badRequest()
                .body(ApiResult.failure(
                        "INVALID_REQUEST",
                        "请求体格式无效"
                ));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiResult<Void>> handleMissingHeader(
            MissingRequestHeaderException exception
    ) {
        return ResponseEntity.badRequest()
                .body(ApiResult.failure(
                        "VALIDATION_ERROR",
                        "缺少必需请求头: " + exception.getHeaderName()
                ));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResult<Void>> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception
    ) {
        return ResponseEntity.badRequest()
                .body(ApiResult.failure(
                        "VALIDATION_ERROR",
                        "请求参数格式无效: " + exception.getName()
                ));
    }

    /** 可预期业务异常：HTTP 状态、业务码和提示信息均由异常自身声明。 */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResult<Void>> handleBusiness(BusinessException exception) {
        return ResponseEntity.status(exception.getStatus())
                .body(ApiResult.failure(
                        exception.getCode(),
                        exception.getMessage()
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handleUnexpected(Exception exception) {
        // 不记录异常堆栈或请求对象，避免日志包含 SQL 参数、密码或摘要。
        log.error(
                "请求处理失败，错误类型={}",
                exception.getClass().getSimpleName()
        );

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResult.failure(
                        "INTERNAL_ERROR",
                        "服务暂时无法处理请求"
                ));
    }

    private ApiResult.FieldError toFieldError(FieldError error) {
        return new ApiResult.FieldError(
                error.getField(),
                "VALIDATION_ERROR",
                error.getDefaultMessage()
        );
    }
}
