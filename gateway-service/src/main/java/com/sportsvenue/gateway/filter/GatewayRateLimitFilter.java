package com.sportsvenue.gateway.filter;

import com.sportsvenue.common.auth.constant.GatewayAuthHeaders;
import com.sportsvenue.gateway.config.GatewayRateLimitProperties;
import com.sportsvenue.gateway.config.GatewayRateLimitProperties.BucketPolicy;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 网关分级令牌桶限流过滤器（执行顺序在 {@link GatewayAuthenticationFilter} 之后）：
 * 1) 公开认证高开销接口（登录/注册/刷新令牌）按客户端连接 IP 限流，保护 BCrypt CPU；
 * 2) 受保护核心交易写接口（预约提交/取消、订单支付/取消）按网关已验签可信 {@code X-User-Id} 限流；
 * 3) 超限时返回统一 {@code 429 RATE_LIMITED} {@code ApiResult} JSON 及 {@code Retry-After} 响应头；
 * 4) Redis 异常时按 Fail-Open 降级放行，避免限流器故障误杀正常业务流量。
 */
@Component
public class GatewayRateLimitFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(GatewayRateLimitFilter.class);
    private static final String KEY_PREFIX = "gw:rl:";
    private static final Set<String> AUTH_POST_PATHS = Set.of(
            "/api/auth/sessions",
            "/api/users",
            "/api/auth/tokens/refresh"
    );
    private static final Pattern TRADE_WRITE_PATTERN = Pattern.compile(
            "^(/api/bookings|/api/bookings/[^/]+/cancel|/api/orders/[^/]+/(pay|cancel))$"
    );

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> TOKEN_BUCKET_SCRIPT = loadScript();

    private final ReactiveStringRedisTemplate redis;
    private final GatewayRateLimitProperties properties;
    private final GatewayErrorResponseWriter errorResponseWriter;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    public GatewayRateLimitFilter(
            ReactiveStringRedisTemplate redis,
            GatewayRateLimitProperties properties,
            GatewayErrorResponseWriter errorResponseWriter,
            Clock applicationClock,
            MeterRegistry meterRegistry
    ) {
        this.redis = redis;
        this.properties = properties;
        this.errorResponseWriter = errorResponseWriter;
        this.clock = applicationClock;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public int getOrder() {
        return -90;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!properties.isEnabled()) {
            return chain.filter(exchange);
        }

        ServerHttpRequest request = exchange.getRequest();
        if (!HttpMethod.POST.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        RateLimitTarget target = resolveTarget(request);
        if (target == null) {
            return chain.filter(exchange);
        }

        String redisKey = KEY_PREFIX + target.group() + ":" + target.subject();
        List<String> keys = List.of(redisKey);
        List<String> args = List.of(
                String.valueOf(target.policy().getReplenishRate()),
                String.valueOf(target.policy().getBurstCapacity()),
                String.valueOf(clock.millis()),
                "1"
        );

        return redis.execute(TOKEN_BUCKET_SCRIPT, keys, args)
                .next()
                .map(this::parseDecision)
                .onErrorResume(ex -> {
                    log.warn("网关限流执行 Redis 脚本异常，已按 Fail-Open 降级放行，group={}，错误类型={}",
                            target.group(), ex.getClass().getSimpleName());
                    return Mono.just(RateLimitDecision.allow());
                })
                .defaultIfEmpty(RateLimitDecision.allow())
                .flatMap(decision -> {
                    if (decision.allowed()) {
                        return chain.filter(exchange);
                    }
                    meterRegistry.counter("sportsvenue.gateway.rate_limit.rejected", "group", target.group()).increment();
                    long retryAfterSeconds = Math.max(1L, (decision.retryAfterMs() + 999L) / 1000L);
                    exchange.getResponse().getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
                    return errorResponseWriter.write(
                            exchange,
                            HttpStatus.TOO_MANY_REQUESTS,
                            "RATE_LIMITED",
                            "请求过于频繁，请稍后再试"
                    );
                });
    }

    private RateLimitTarget resolveTarget(ServerHttpRequest request) {
        String path = request.getURI().getRawPath();
        if (path == null) {
            return null;
        }
        if (AUTH_POST_PATHS.contains(path)) {
            return new RateLimitTarget("auth", resolveClientIp(request), properties.getAuth());
        }
        if (TRADE_WRITE_PATTERN.matcher(path).matches()) {
            String userId = request.getHeaders().getFirst(GatewayAuthHeaders.USER_ID);
            String subject = (userId != null && !userId.isBlank())
                    ? "u:" + userId.trim()
                    : "ip:" + resolveClientIp(request);
            return new RateLimitTarget("trade", subject, properties.getTrade());
        }
        return null;
    }

    private String resolveClientIp(ServerHttpRequest request) {
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        if (remoteAddress == null) {
            return "unknown";
        }
        if (remoteAddress.getAddress() != null) {
            return remoteAddress.getAddress().getHostAddress();
        }
        return remoteAddress.getHostString();
    }

    private RateLimitDecision parseDecision(List<?> rawResult) {
        if (rawResult == null || rawResult.size() < 3) {
            return RateLimitDecision.allow();
        }
        long allowed = toLong(rawResult.get(0), 1L);
        long retryAfterMs = toLong(rawResult.get(2), 1000L);
        return new RateLimitDecision(allowed == 1L, Math.max(0L, retryAfterMs));
    }

    private long toLong(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value != null) {
            try {
                return Long.parseLong(value.toString().trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    @SuppressWarnings("rawtypes")
    private static DefaultRedisScript<List> loadScript() {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("redis/token_bucket_rate_limit.lua"));
        script.setResultType(List.class);
        return script;
    }

    private record RateLimitTarget(String group, String subject, BucketPolicy policy) {
    }

    private record RateLimitDecision(boolean allowed, long retryAfterMs) {
        static RateLimitDecision allow() {
            return new RateLimitDecision(true, 0L);
        }
    }
}
