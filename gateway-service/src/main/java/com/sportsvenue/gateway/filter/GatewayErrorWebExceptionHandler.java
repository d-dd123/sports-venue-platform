package com.sportsvenue.gateway.filter;

import io.netty.handler.timeout.ReadTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.PrematureCloseException;

import java.io.IOException;
import java.net.ConnectException;
import java.nio.channels.ClosedChannelException;
import java.util.concurrent.TimeoutException;

/**
 * 网关全局异常处理器：
 * 优先级高于 Spring Boot 默认 {@code DefaultErrorWebExceptionHandler}(-1)，
 * 将路由未命中、下游连接失败、下游超时与未预期异常统一转换为 {@code ApiResult} JSON 响应。
 */
@Component
@Order(-2)
public class GatewayErrorWebExceptionHandler implements ErrorWebExceptionHandler, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorWebExceptionHandler.class);

    private final GatewayErrorResponseWriter errorResponseWriter;

    public GatewayErrorWebExceptionHandler(GatewayErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public int getOrder() {
        return -2;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(ex);
        }

        String method = exchange.getRequest().getMethod().name();
        String path = exchange.getRequest().getPath().pathWithinApplication().value();

        if (ex instanceof ResponseStatusException responseStatusException) {
            return handleResponseStatusException(exchange, method, path, responseStatusException);
        }
        if (hasCause(ex, TimeoutException.class) || hasCause(ex, ReadTimeoutException.class)) {
            log.warn("网关转发下游响应超时，method={}，path={}，errorType={}",
                    method, path, ex.getClass().getSimpleName());
            return errorResponseWriter.write(
                    exchange,
                    HttpStatus.GATEWAY_TIMEOUT,
                    "GATEWAY_TIMEOUT",
                    "下游服务响应超时，请稍后重试"
            );
        }
        if (hasCause(ex, ConnectException.class)
                || hasCause(ex, PrematureCloseException.class)
                || hasCause(ex, ClosedChannelException.class)
                || hasCause(ex, IOException.class)) {
            log.warn("网关连接下游服务失败，method={}，path={}，errorType={}",
                    method, path, ex.getClass().getSimpleName());
            return errorResponseWriter.write(
                    exchange,
                    HttpStatus.BAD_GATEWAY,
                    "BAD_GATEWAY",
                    "下游服务暂时不可用，请稍后重试"
            );
        }

        log.error("网关请求处理失败，method={}，path={}，errorType={}",
                method, path, ex.getClass().getSimpleName(), ex);
        return errorResponseWriter.write(
                exchange,
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "网关暂时无法处理请求"
        );
    }

    private Mono<Void> handleResponseStatusException(
            ServerWebExchange exchange,
            String method,
            String path,
            ResponseStatusException exception
    ) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        return switch (status) {
            case NOT_FOUND -> errorResponseWriter.write(
                    exchange,
                    HttpStatus.NOT_FOUND,
                    "NOT_FOUND",
                    "请求的接口不存在"
            );
            case METHOD_NOT_ALLOWED -> errorResponseWriter.write(
                    exchange,
                    HttpStatus.METHOD_NOT_ALLOWED,
                    "METHOD_NOT_ALLOWED",
                    "不支持的请求方法"
            );
            case GATEWAY_TIMEOUT -> {
                log.warn("网关转发下游响应超时，method={}，path={}，status=504", method, path);
                yield errorResponseWriter.write(
                        exchange,
                        HttpStatus.GATEWAY_TIMEOUT,
                        "GATEWAY_TIMEOUT",
                        "下游服务响应超时，请稍后重试"
                );
            }
            case SERVICE_UNAVAILABLE -> {
                log.warn("网关转发下游服务不可用，method={}，path={}，status=503", method, path);
                yield errorResponseWriter.write(
                        exchange,
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "SERVICE_UNAVAILABLE",
                        "下游服务暂时不可用，请稍后重试"
                );
            }
            case BAD_GATEWAY -> {
                log.warn("网关连接下游服务异常，method={}，path={}，status=502", method, path);
                yield errorResponseWriter.write(
                        exchange,
                        HttpStatus.BAD_GATEWAY,
                        "BAD_GATEWAY",
                        "下游服务暂时不可用，请稍后重试"
                );
            }
            default -> {
                if (status.is4xxClientError()) {
                    yield errorResponseWriter.write(
                            exchange,
                            status,
                            "INVALID_REQUEST",
                            "请求无效"
                    );
                }
                log.error("网关返回异常状态，method={}，path={}，status={}",
                        method, path, status.value(), exception);
                yield errorResponseWriter.write(
                        exchange,
                        status,
                        "INTERNAL_ERROR",
                        "网关暂时无法处理请求"
                );
            }
        };
    }

    private boolean hasCause(Throwable throwable, Class<? extends Throwable> targetType) {
        Throwable cursor = throwable;
        int depth = 0;
        while (cursor != null && depth < 16) {
            if (targetType.isInstance(cursor)) {
                return true;
            }
            cursor = cursor.getCause();
            depth++;
        }
        return false;
    }
}
