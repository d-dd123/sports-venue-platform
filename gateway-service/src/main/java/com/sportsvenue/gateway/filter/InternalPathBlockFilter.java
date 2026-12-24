package com.sportsvenue.gateway.filter;

import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * 内部接口路径封堵过滤器（WebFlux {@link WebFilter}）：
 * 在路由匹配之前拦截所有外部指向 {@code /internal} 与 {@code /internal/**} 的请求，
 * 统一返回 403 {@code ApiResult} 响应，避免因未配置对应路由而失效或落入默认 404 JSON。
 */
@Component
public class InternalPathBlockFilter implements WebFilter, Ordered {

    private static final String INTERNAL_PREFIX = "/internal/";
    private static final String INTERNAL_EXACT = "/internal";

    private final GatewayErrorResponseWriter errorResponseWriter;

    public InternalPathBlockFilter(GatewayErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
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
