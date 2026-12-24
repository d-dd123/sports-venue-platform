package com.sportsvenue.common.web;

import com.sportsvenue.common.exception.BusinessException;
import com.sportsvenue.common.response.ApiResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.ArrayList;
import java.util.List;

/**
 * Servlet 微服务共用的全局异常处理器：
 * 统一将请求校验异常、标准 Spring MVC 4xx 异常与 {@link BusinessException} 转换为 {@link ApiResult} 失败响应。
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

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResult<Void>> handleHandlerMethodValidation(
            HandlerMethodValidationException exception
    ) {
        List<ApiResult.FieldError> details = new ArrayList<>();
        for (ParameterValidationResult result : exception.getParameterValidationResults()) {
            String paramName = result.getMethodParameter().getParameterName();
            String field = (paramName != null && !paramName.isBlank()) ? paramName : "parameter";
            result.getResolvableErrors().forEach(error -> details.add(
                    new ApiResult.FieldError(
                            field,
                            "VALIDATION_ERROR",
                            error.getDefaultMessage() != null ? error.getDefaultMessage() : "请求参数无效"
                    )
            ));
        }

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

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResult<Void>> handleMissingParameter(
            MissingServletRequestParameterException exception
    ) {
        return ResponseEntity.badRequest()
                .body(ApiResult.failure(
                        "VALIDATION_ERROR",
                        "缺少必需请求参数: " + exception.getParameterName()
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

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResult<Void>> handleNoResourceFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResult.failure(
                        "NOT_FOUND",
                        "请求的资源不存在"
                ));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResult<Void>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception
    ) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResult.failure(
                        "METHOD_NOT_ALLOWED",
                        "不支持的请求方法: " + exception.getMethod()
                ));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResult<Void>> handleMediaTypeNotSupported() {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ApiResult.failure(
                        "UNSUPPORTED_MEDIA_TYPE",
                        "不支持的请求内容类型"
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
    public ResponseEntity<ApiResult<Void>> handleUnexpected(
            Exception exception,
            HttpServletRequest request
    ) {
        // 仅记录请求方法、路径（不含查询串/请求头/请求体）与异常堆栈，兼顾排障与敏感信息保护。
        log.error(
                "请求处理失败，method={}，path={}，errorType={}",
                request != null ? request.getMethod() : "UNKNOWN",
                request != null ? request.getRequestURI() : "UNKNOWN",
                exception.getClass().getSimpleName(),
                exception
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
