package com.sportsvenue.user.auth.support;

import com.sportsvenue.user.auth.service.AccessTokenAuthService;
import com.sportsvenue.user.shared.exception.BusinessException;
import com.sportsvenue.user.shared.web.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Spring Security JWT 认证过滤器：
 * 从请求头提取 Authorization Bearer Token，委派 {@link AccessTokenAuthService} 完成权威认证，
 * 成功后构造 Authentication 写入 {@link SecurityContextHolder}。
 *
 * <p>本类不标注 @Component，而是在 {@code SecurityConfiguration} 中手动装配进 SecurityFilterChain，
 * 避免被 Spring Boot 同时注册为全局 Servlet Filter 导致重复执行。</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String ROLE_PREFIX = "ROLE_";

    private final AccessTokenAuthService accessTokenAuthService;
    private final SecurityErrorResponseWriter errorResponseWriter;

    public JwtAuthenticationFilter(
            AccessTokenAuthService accessTokenAuthService,
            SecurityErrorResponseWriter errorResponseWriter
    ) {
        this.accessTokenAuthService = accessTokenAuthService;
        this.errorResponseWriter = errorResponseWriter;
    }

    /**
     * 仅对需要用户 JWT 认证的 /api/** 路径生效；
     * 跳过非 /api/** 路径（如 /internal/**、/actuator/**）以及无需访问令牌的公开认证接口，
     * 防止客户端误携带过期 Authorization 头时阻塞注册、登录或刷新请求。
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (!path.startsWith("/api/")) {
            return true;
        }
        if (HttpMethod.POST.matches(request.getMethod())) {
            return "/api/users".equals(path)
                    || "/api/auth/sessions".equals(path)
                    || "/api/auth/tokens/refresh".equals(path);
        }
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authorizationHeader = request.getHeader(HttpHeaders.AUTHORIZATION);

        // 未携带 Authorization 头时直接放行，交由 Spring Security 授权规则裁决（受保护接口将触发 401）
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            // 1. 执行 JWT 验签 -> Redis 撤销检查 -> MySQL 账号与版本核对 -> 加载最新全局角色
            AuthenticatedUser authenticatedUser =
                    accessTokenAuthService.authenticate(authorizationHeader);

            // 2. 将全局角色映射为 Spring Security 标准 ROLE_ 前缀权限（供 hasRole / @PreAuthorize 使用）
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

            // 3. 使用空上下文写入当前请求的 Authentication，避免污染或共享旧上下文
            SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
            securityContext.setAuthentication(authentication);
            SecurityContextHolder.setContext(securityContext);
        } catch (BusinessException exception) {
            // 认证失败或依赖不可用（401 / 503）时清理上下文并直接返回统一 ApiResult 响应
            SecurityContextHolder.clearContext();
            errorResponseWriter.write(
                    response,
                    exception.getStatus(),
                    exception.getCode(),
                    exception.getMessage()
            );
            return;
        }

        filterChain.doFilter(request, response);
    }
}
