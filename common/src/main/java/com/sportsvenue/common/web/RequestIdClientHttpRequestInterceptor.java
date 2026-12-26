package com.sportsvenue.common.web;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * 服务间同步 {@code RestClient} 透传拦截器：将当前线程 MDC 中的 {@code X-Request-Id} 自动注入下游内部 HTTP 请求头。
 */
public class RequestIdClientHttpRequestInterceptor implements ClientHttpRequestInterceptor {

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        String requestId = RequestIdContext.currentRequestId();
        if (requestId != null && !request.getHeaders().containsKey(RequestIdContext.HEADER_NAME)) {
            request.getHeaders().set(RequestIdContext.HEADER_NAME, requestId);
        }
        return execution.execute(request, body);
    }
}
