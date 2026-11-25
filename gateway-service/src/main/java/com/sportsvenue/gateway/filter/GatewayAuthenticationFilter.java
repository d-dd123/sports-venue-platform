package com.sportsvenue.gateway.filter;

import com.sportsvenue.common.auth.constant.GatewayAuthHeaders;
import com.sportsvenue.common.auth.verifier.GatewayAuthProperties;
import com.sportsvenue.gateway.security.jwt.InvalidAccessTokenException;
import com.sportsvenue.gateway.security.jwt.JwtAccessTokenVerifier;
import com.sportsvenue.gateway.security.jwt.ParsedAccessToken;
import com.sportsvenue.gateway.security.session.ReactiveSessionChecker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Set;

/**
 * 网关统一认证与上下文透传全局过滤器：
 * 1) 剥离客户端伪造的 {@code X-Gateway-Key} 与 {@code X-User-*} 请求头；
 * 2) 公开白名单接口仅注入 {@code X-Gateway-Key} 后放行；
 * 3) 受保护接口校验 Bearer JWT 签名/有效期及 Redis {@code auth:session:{sid}} 会话存在性，
 *    通过后注入可信 {@code X-User-*} 请求头转发给下游微服务。
 */
@Component
public class GatewayAuthenticationFilter implements GlobalFilter, Ordered {

    private static final Logger log =
            LoggerFactory.getLogger(GatewayAuthenticationFilter.class);

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Set<String> PUBLIC_POST_PATHS = Set.of(
            "/api/users",
            "/api/auth/sessions",
            "/api/auth/tokens/refresh"
    );
    private static final Set<String> PUBLIC_GET_PATHS = Set.of(
            "/actuator/health",
            "/actuator/info"
    );

    private final JwtAccessTokenVerifier jwtAccessTokenVerifier;
    private final ReactiveSessionChecker sessionChecker;
    private final GatewayAuthProperties gatewayAuthProperties;
    private final GatewayErrorResponseWriter errorResponseWriter;

    public GatewayAuthenticationFilter(
            JwtAccessTokenVerifier jwtAccessTokenVerifier,
            ReactiveSessionChecker sessionChecker,
            GatewayAuthProperties gatewayAuthProperties,
            GatewayErrorResponseWriter errorResponseWriter
    ) {
        this.jwtAccessTokenVerifier = jwtAccessTokenVerifier;
        this.sessionChecker = sessionChecker;
        this.gatewayAuthProperties = gatewayAuthProperties;
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public int getOrder() {
        return -100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (isPublicRequest(request)) {
            ServerHttpRequest mutated = request.mutate()
                    .headers(headers -> {
                        GatewayAuthHeaders.ALL_TRUSTED_HEADERS.forEach(headers::remove);
                        headers.set(GatewayAuthHeaders.GATEWAY_KEY, gatewayAuthProperties.getGatewayKey());
                    })
                    .build();
            return chain.filter(exchange.mutate().request(mutated).build());
        }

        String authorizationHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        String token;
        ParsedAccessToken parsed;
        try {
            token = extractBearerToken(authorizationHeader);
            parsed = jwtAccessTokenVerifier.verify(token);
        } catch (InvalidAccessTokenException exception) {
            return errorResponseWriter.write(
                    exchange,
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_INVALID_TOKEN",
                    exception.getMessage()
            );
        }

        return sessionChecker.sessionExists(parsed.sessionId())
                .flatMap(exists -> {
                    if (!Boolean.TRUE.equals(exists)) {
                        return errorResponseWriter.write(
                                exchange,
                                HttpStatus.UNAUTHORIZED,
                                "AUTH_SESSION_STALE",
                                "登录会话已失效，请重新登录"
                        );
                    }

                    ServerHttpRequest mutated = request.mutate()
                            .headers(headers -> {
                                GatewayAuthHeaders.ALL_TRUSTED_HEADERS.forEach(headers::remove);
                                headers.set(GatewayAuthHeaders.GATEWAY_KEY, gatewayAuthProperties.getGatewayKey());
                                headers.set(GatewayAuthHeaders.USER_ID, parsed.userId().toString());
                                headers.set(GatewayAuthHeaders.USER_SESSION_ID, parsed.sessionId());
                                headers.set(GatewayAuthHeaders.USER_TOKEN_ID, parsed.tokenId());
                                headers.set(GatewayAuthHeaders.USER_ROLES, String.join(",", parsed.roles()));
                                headers.set(GatewayAuthHeaders.USER_TOKEN_VERSION, parsed.tokenVersion().toString());
                                headers.set(
                                        GatewayAuthHeaders.USER_EXPIRES_AT,
                                        String.valueOf(parsed.expiresAt().getEpochSecond())
                                );
                            })
                            .build();

                    return chain.filter(exchange.mutate().request(mutated).build());
                })
                .onErrorResume(exception -> {
                    log.error("网关校验 Redis 会话状态失败，sessionId={}，错误类型={}",
                            parsed.sessionId(), exception.getClass().getSimpleName());
                    return errorResponseWriter.write(
                            exchange,
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "AUTH_STATE_UNAVAILABLE",
                            "认证服务暂时不可用，请稍后重试"
                    );
                });
    }

    private boolean isPublicRequest(ServerHttpRequest request) {
        HttpMethod method = request.getMethod();
        if (HttpMethod.OPTIONS.equals(method)) {
            return true;
        }
        String path = request.getPath().value();
        if (HttpMethod.POST.equals(method)) {
            return PUBLIC_POST_PATHS.contains(path);
        }
        if (HttpMethod.GET.equals(method)) {
            return PUBLIC_GET_PATHS.contains(path);
        }
        return false;
    }

    private String extractBearerToken(String authorizationHeader) {
        if (authorizationHeader == null
                || authorizationHeader.length() <= BEARER_PREFIX.length()
                || !authorizationHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new InvalidAccessTokenException();
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty() || containsWhitespace(token)) {
            throw new InvalidAccessTokenException();
        }
        return token;
    }

    private boolean containsWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
