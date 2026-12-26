package com.sportsvenue.common.web;

import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 跨服务链路请求标识（{@code X-Request-Id}）与 SLF4J MDC 上下文工具：
 * 1) 仅通过 HTTP 请求/响应头及日志 MDC、审计表 {@code trace_id} 传递，绝不写入 {@code ApiResult} JSON 响应体；
 * 2) 对外部传入值严格做字符白名单与 64 字符上限清洗，防止日志注入与审计表字段超长。
 */
public final class RequestIdContext {

    public static final String HEADER_NAME = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private static final Pattern SAFE_REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    private RequestIdContext() {
    }

    /**
     * 校验并规范化外部传入的请求标识；缺失或不合法时生成 32 位小写无连字符 UUID。
     */
    public static String normalizeOrGenerate(String rawRequestId) {
        if (rawRequestId != null) {
            String trimmed = rawRequestId.trim();
            if (SAFE_REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
                return trimmed;
            }
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 读取当前线程 MDC 中的请求标识（无上下文时返回 {@code null}）。
     */
    public static String currentRequestId() {
        String value = MDC.get(MDC_KEY);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }
}
