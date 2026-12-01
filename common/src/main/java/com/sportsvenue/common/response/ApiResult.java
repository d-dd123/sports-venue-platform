package com.sportsvenue.common.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Getter;

import java.util.List;

/**
 * 统一响应体；业务码不代表 HTTP 状态码，HTTP 状态由接口设置。
 * 204 响应不使用本类。
 *
 * @param <T> 响应数据类型
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
@Getter
public final class ApiResult<T> {

    private final String code;
    private final String message;
    private final T data;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final List<FieldError> details;

    private ApiResult(String code, String message, T data, List<FieldError> details) {
        this.code = requireText(code, "code");
        if (!code.matches("[A-Z][A-Z0-9_]*")) {
            throw new IllegalArgumentException("code must be a stable business identifier");
        }
        this.message = requireText(message, "message");
        this.data = data;
        this.details = details == null || details.isEmpty() ? null : List.copyOf(details);
    }

    public static <T> ApiResult<T> success(T data) {
        return new ApiResult<>("SUCCESS", "操作成功", data, null);
    }

    public static <T> ApiResult<T> of(String code, String message, T data) {
        return new ApiResult<>(code, message, data, null);
    }

    public static ApiResult<Void> failure(String code, String message) {
        return failure(code, message, null);
    }

    public static ApiResult<Void> failure(
            String code, String message, List<FieldError> details) {
        if ("SUCCESS".equals(code)) {
            throw new IllegalArgumentException("failure code must not be SUCCESS");
        }
        return new ApiResult<>(code, message, null, details);
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    /** 字段校验错误；message 可省略，不包含被拒绝的密码或令牌等敏感值。 */
    @Getter
    public static final class FieldError {

        private final String field;
        private final String code;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        private final String message;

        public FieldError(String field, String code, String message) {
            this.field = requireText(field, "field");
            this.code = requireText(code, "code");
            this.message = message;
        }

    }
}
