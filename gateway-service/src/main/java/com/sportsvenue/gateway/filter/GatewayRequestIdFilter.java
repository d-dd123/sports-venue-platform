package com.sportsvenue.gateway.filter;

import com.sportsvenue.common.web.RequestIdContext;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * 网关入口请求标识（{@code X-Request-Id}）生成与透传过滤器：
 * 校验并清洗客户端传入的 {@code X-Request-Id}（缺失或非法时生成 32 位 UUID），
 * 同步注入下游请求头与客户端响应头，用于跨服务日志关联与审计表 {@code trace_id} 留痕。
 */
@Component
public class GatewayRequestIdFilter implements WebFilter, Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String requestId = RequestIdContext.normalizeOrGenerate(
                exchange.getRequest().getHeaders().getFirst(RequestIdContext.HEADER_NAME)
        );
        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header(RequestIdContext.HEADER_NAME, requestId)
                .build();
        exchange.getResponse().beforeCommit(() -> {
            exchange.getResponse().getHeaders().set(RequestIdContext.HEADER_NAME, requestId);
            return Mono.empty();
        });
        exchange.getAttributes().put(RequestIdContext.MDC_KEY, requestId);
        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }
}
