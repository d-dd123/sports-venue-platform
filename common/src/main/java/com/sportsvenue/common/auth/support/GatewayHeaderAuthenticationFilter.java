package com.sportsvenue.common.auth.support;

import com.sportsvenue.common.auth.constant.GatewayAuthHeaders;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.verifier.GatewayKeyVerifier;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 下游业务服务共用的网关可信请求头认证过滤器：
 * 1) 对 /api/** 请求校验 {@code X-Gateway-Key}，拒绝绕过网关的直连访问；
 * 2) 若请求携带网关注入的 {@code X-User-*} 用户身份头，解析构造 {@link AuthenticatedUser} 并写入 {@link SecurityContextHolder}；
 * 3) 若未携带 {@code X-User-Id}（如公开接口），不设置认证上下文直接放行交由 Spring Security 授权规则裁决。
 *
 * <p>本类不标注 @Component，由 {@link com.sportsvenue.common.auth.config.ServiceSecurityAutoConfiguration} 手动装配进过滤链。</p>
 */
public class GatewayHeaderAuthenticationFilter extends OncePerRequestFilter {

    private static final String API_PATH_PREFIX = "/api/";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String INVALID_GATEWAY_KEY_CODE = "AUTH_INVALID_GATEWAY_KEY";
    private static final String INVALID_GATEWAY_KEY_MESSAGE = "非法请求来源";
    private static final String INVALID_TOKEN_CODE = "AUTH_INVALID_TOKEN";
    private static final String INVALID_TOKEN_MESSAGE = "访问令牌无效或已过期";

    private final GatewayKeyVerifier gatewayKeyVerifier;
    private final SecurityErrorResponseWriter errorResponseWriter;

    public GatewayHeaderAuthenticationFilter(
            GatewayKeyVerifier gatewayKeyVerifier,
            SecurityErrorResponseWriter errorResponseWriter
    ) {
        this.gatewayKeyVerifier = gatewayKeyVerifier;
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith(API_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String providedGatewayKey = request.getHeader(GatewayAuthHeaders.GATEWAY_KEY);
        if (!gatewayKeyVerifier.matches(providedGatewayKey)) {
            SecurityContextHolder.clearContext();
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    INVALID_GATEWAY_KEY_CODE,
                    INVALID_GATEWAY_KEY_MESSAGE
            );
            return;
        }

        String rawUserId = request.getHeader(GatewayAuthHeaders.USER_ID);
        if (rawUserId == null || rawUserId.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        AuthenticatedUser authenticatedUser = parseAuthenticatedUser(request, rawUserId);
        if (authenticatedUser == null) {
            SecurityContextHolder.clearContext();
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    INVALID_TOKEN_CODE,
                    INVALID_TOKEN_MESSAGE
            );
            return;
        }

        List<SimpleGrantedAuthority> authorities = authenticatedUser.roles()
                .stream()
                .map(role -> new SimpleGrantedAuthority(ROLE_PREFIX + role))
                .toList();

        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        authenticatedUser,
                        null,
                        authorities
                );

        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);

        filterChain.doFilter(request, response);
    }

    private AuthenticatedUser parseAuthenticatedUser(HttpServletRequest request, String rawUserId) {
        Long userId = parsePositiveLong(rawUserId);
        String sessionId = trimToNull(request.getHeader(GatewayAuthHeaders.USER_SESSION_ID));
        String tokenId = trimToNull(request.getHeader(GatewayAuthHeaders.USER_TOKEN_ID));
        Long tokenVersion = parseNonNegativeLong(request.getHeader(GatewayAuthHeaders.USER_TOKEN_VERSION));
        Instant expiresAt = parseEpochSeconds(request.getHeader(GatewayAuthHeaders.USER_EXPIRES_AT));
        List<String> roles = parseRoles(request.getHeader(GatewayAuthHeaders.USER_ROLES));

        if (userId == null || sessionId == null || tokenId == null || tokenVersion == null || expiresAt == null) {
            return null;
        }

        return new AuthenticatedUser(userId, sessionId, tokenId, roles, tokenVersion, expiresAt);
    }

    private Long parsePositiveLong(String rawValue) {
        String trimmed = trimToNull(rawValue);
        if (trimmed == null) {
            return null;
        }
        try {
            long parsed = Long.parseLong(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Long parseNonNegativeLong(String rawValue) {
        String trimmed = trimToNull(rawValue);
        if (trimmed == null) {
            return null;
        }
        try {
            long parsed = Long.parseLong(trimmed);
            return parsed >= 0 ? parsed : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Instant parseEpochSeconds(String rawValue) {
        String trimmed = trimToNull(rawValue);
        if (trimmed == null) {
            return null;
        }
        try {
            return Instant.ofEpochSecond(Long.parseLong(trimmed));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private List<String> parseRoles(String rawRoles) {
        if (rawRoles == null || rawRoles.isBlank()) {
            return List.of();
        }
        String[] parts = rawRoles.split(",");
        List<String> roles = new ArrayList<>(parts.length);
        for (String part : parts) {
            String role = part.trim();
            if (!role.isEmpty()) {
                roles.add(role);
            }
        }
        return List.copyOf(roles);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
