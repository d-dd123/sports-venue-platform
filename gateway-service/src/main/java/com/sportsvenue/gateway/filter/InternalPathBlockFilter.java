package com.sportsvenue.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 内部接口路径封堵过滤器：禁止任何外部请求通过网关访问 {@code /internal/**}。
 */
@Component
public class InternalPathBlockFilter implements GlobalFilter, Ordered {

    private static final String INTERNAL_PREFIX = "/internal/";
    private static final String INTERNAL_EXACT = "/internal";

    private final GatewayErrorResponseWriter errorResponseWriter;

    public InternalPathBlockFilter(GatewayErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public int getOrder() {
        return -200;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (INTERNAL_EXACT.equals(path) || path.startsWith(INTERNAL_PREFIX)) {
            return errorResponseWriter.write(
                    exchange,
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "禁止通过网关访问内部接口"
            );
        }
        return chain.filter(exchange);
    }
}
