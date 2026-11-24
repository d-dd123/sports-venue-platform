package com.sportsvenue.user.auth.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.common.response.ApiResult;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Spring Security 过滤链统一 JSON 错误响应写入器。
 * 过滤器链执行在 DispatcherServlet 之前，无法直接进入 @RestControllerAdvice，
 * 因此通过本组件统一输出与全局异常处理器一致的 {@link ApiResult} 格式。
 */
@Component
public class SecurityErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public SecurityErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 写出指定 HTTP 状态码与业务错误码的 ApiResult 失败 JSON 响应。
     */
    public void write(
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String message
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(
                response.getWriter(),
                ApiResult.failure(code, message)
        );
    }
}
