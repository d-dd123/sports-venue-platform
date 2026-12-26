package com.sportsvenue.gateway.filter;

import com.sportsvenue.common.auth.constant.GatewayAuthHeaders;
import com.sportsvenue.common.auth.verifier.GatewayAuthProperties;
import com.sportsvenue.common.web.RequestIdContext;
import com.sportsvenue.gateway.security.authz.ReactiveAuthorizationCache;
import com.sportsvenue.gateway.security.authz.UserAuthorizationClient;
import com.sportsvenue.gateway.security.authz.UserAuthorizationSnapshot;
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

import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 网关统一认证与上下文透传全局过滤器：
 * 1) 剥离客户端伪造的 {@code X-Gateway-Key} 与 {@code X-User-*} 请求头；
 * 2) 公开白名单接口仅注入 {@code X-Gateway-Key} 后放行；
 * 3) 受保护接口依次校验 Bearer JWT 签名/有效期、Redis {@code auth:session:{sid}} 会话存在性，
 *    以及 user-service 权威账号状态、{@code token_version} 和最新全局角色；
 *    全部通过后注入可信 {@code X-User-*} 请求头转发给下游微服务。
 */
@Component
public class GatewayAuthenticationFilter implements GlobalFilter, Ordered {

    private static final Logger log =
            LoggerFactory.getLogger(GatewayAuthenticationFilter.class);

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ACTIVE_STATUS = "ACTIVE";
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
    private final ReactiveAuthorizationCache authorizationCache;
    private final UserAuthorizationClient userAuthorizationClient;
    private final GatewayAuthProperties gatewayAuthProperties;
    private final GatewayErrorResponseWriter errorResponseWriter;

    public GatewayAuthenticationFilter(
            JwtAccessTokenVerifier jwtAccessTokenVerifier,
            ReactiveSessionChecker sessionChecker,
            ReactiveAuthorizationCache authorizationCache,
            UserAuthorizationClient userAuthorizationClient,
            GatewayAuthProperties gatewayAuthProperties,
            GatewayErrorResponseWriter errorResponseWriter
    ) {
        this.jwtAccessTokenVerifier = jwtAccessTokenVerifier;
        this.sessionChecker = sessionChecker;
        this.authorizationCache = authorizationCache;
        this.userAuthorizationClient = userAuthorizationClient;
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
        ParsedAccessToken parsed;
        try {
            String token = extractBearerToken(authorizationHeader);
            parsed = jwtAccessTokenVerifier.verify(token);
        } catch (InvalidAccessTokenException exception) {
            return errorResponseWriter.write(
                    exchange,
                    HttpStatus.UNAUTHORIZED,
                    "AUTH_INVALID_TOKEN",
                    exception.getMessage()
            );
        }

        String requestId = request.getHeaders().getFirst(RequestIdContext.HEADER_NAME);
        return resolveAuthorization(parsed, requestId)
                .onErrorResume(exception -> {
                    log.error("网关校验会话或权威授权状态失败，requestId={}，sessionId={}，错误类型={}",
                            requestId, parsed.sessionId(), exception.getClass().getSimpleName());
                    return Mono.just(AuthCheckResult.unavailable());
                })
                .flatMap(result -> switch (result.status()) {
                    case UNAVAILABLE -> errorResponseWriter.write(
                            exchange,
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "AUTH_STATE_UNAVAILABLE",
                            "认证服务暂时不可用，请稍后重试"
                    );
                    case STALE -> writeStaleSession(exchange);
                    case AUTHORIZED -> forwardAuthorized(exchange, chain, request, parsed, result.snapshot());
                });
    }

    private Mono<AuthCheckResult> resolveAuthorization(ParsedAccessToken parsed, String requestId) {
        return Mono.zip(
                        sessionChecker.sessionExists(parsed.sessionId()),
                        authorizationCache.findCached(parsed.userId())
                )
                .flatMap(tuple -> {
                    Boolean exists = tuple.getT1();
                    Optional<UserAuthorizationSnapshot> cached = tuple.getT2();
                    if (!Boolean.TRUE.equals(exists)) {
                        return Mono.just(AuthCheckResult.stale());
                    }
                    if (cached.isPresent() && !isTokenNewerThanCached(parsed, cached.get())) {
                        return Mono.just(evaluateAuthorization(parsed, cached));
                    }
                    return userAuthorizationClient.fetchAuthorization(parsed.userId(), requestId)
                            .map(Optional::of)
                            .defaultIfEmpty(Optional.empty())
                            .map(optionalAuthz -> evaluateAuthorization(parsed, optionalAuthz));
                });
    }

    /**
     * 若访问令牌携带的 tokenVersion 大于缓存快照版本（说明已发生版本递增且缓存偶发滞后），
     * 穿透回源 user-service 刷新缓存，避免误拒合法新会话。
     */
    private boolean isTokenNewerThanCached(ParsedAccessToken parsed, UserAuthorizationSnapshot cached) {
        return parsed.tokenVersion() != null
                && cached.tokenVersion() != null
                && parsed.tokenVersion() > cached.tokenVersion();
    }

    private AuthCheckResult evaluateAuthorization(
            ParsedAccessToken parsed,
            Optional<UserAuthorizationSnapshot> optionalAuthz
    ) {
        if (optionalAuthz.isEmpty()) {
            return AuthCheckResult.stale();
        }
        UserAuthorizationSnapshot authz = optionalAuthz.get();
        if (!ACTIVE_STATUS.equals(authz.accountStatus())
                || !Objects.equals(authz.tokenVersion(), parsed.tokenVersion())
                || authz.roles().isEmpty()) {
            return AuthCheckResult.stale();
        }
        return AuthCheckResult.authorized(authz);
    }

    private Mono<Void> forwardAuthorized(
            ServerWebExchange exchange,
            GatewayFilterChain chain,
            ServerHttpRequest request,
            ParsedAccessToken parsed,
            UserAuthorizationSnapshot authz
    ) {
        ServerHttpRequest mutated = request.mutate()
                .headers(headers -> {
                    GatewayAuthHeaders.ALL_TRUSTED_HEADERS.forEach(headers::remove);
                    headers.set(GatewayAuthHeaders.GATEWAY_KEY, gatewayAuthProperties.getGatewayKey());
                    headers.set(GatewayAuthHeaders.USER_ID, parsed.userId().toString());
                    headers.set(GatewayAuthHeaders.USER_SESSION_ID, parsed.sessionId());
                    headers.set(GatewayAuthHeaders.USER_TOKEN_ID, parsed.tokenId());
                    headers.set(GatewayAuthHeaders.USER_ROLES, String.join(",", authz.roles()));
                    headers.set(GatewayAuthHeaders.USER_TOKEN_VERSION, authz.tokenVersion().toString());
                    headers.set(
                            GatewayAuthHeaders.USER_EXPIRES_AT,
                            String.valueOf(parsed.expiresAt().getEpochSecond())
                    );
                })
                .build();

        return chain.filter(exchange.mutate().request(mutated).build());
    }

    private Mono<Void> writeStaleSession(ServerWebExchange exchange) {
        return errorResponseWriter.write(
                exchange,
                HttpStatus.UNAUTHORIZED,
                "AUTH_SESSION_STALE",
                "登录会话已失效，请重新登录"
        );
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

    private enum AuthCheckStatus {
        AUTHORIZED,
        STALE,
        UNAVAILABLE
    }

    private record AuthCheckResult(AuthCheckStatus status, UserAuthorizationSnapshot snapshot) {

        private static final AuthCheckResult STALE_RESULT = new AuthCheckResult(AuthCheckStatus.STALE, null);
        private static final AuthCheckResult UNAVAILABLE_RESULT = new AuthCheckResult(AuthCheckStatus.UNAVAILABLE, null);

        private static AuthCheckResult authorized(UserAuthorizationSnapshot snapshot) {
            return new AuthCheckResult(AuthCheckStatus.AUTHORIZED, snapshot);
        }

        private static AuthCheckResult stale() {
            return STALE_RESULT;
        }

        private static AuthCheckResult unavailable() {
            return UNAVAILABLE_RESULT;
        }
    }
}
