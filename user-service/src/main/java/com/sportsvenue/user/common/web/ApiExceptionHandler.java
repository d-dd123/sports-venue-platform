package com.sportsvenue.user.common.web;

import com.sportsvenue.user.common.response.ApiResult;
import com.sportsvenue.user.registration.exception.PhoneAlreadyRegisteredException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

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

    @ExceptionHandler(PhoneAlreadyRegisteredException.class)
    public ResponseEntity<ApiResult<Void>> handlePhoneConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResult.failure(
                        "USER_PHONE_TAKEN",
                        "手机号已注册"
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResult<Void>> handleUnexpected(Exception exception) {
        // 不记录异常堆栈或请求对象，避免日志包含 SQL 参数、密码或摘要。
        log.error(
                "注册请求处理失败，错误类型={}",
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