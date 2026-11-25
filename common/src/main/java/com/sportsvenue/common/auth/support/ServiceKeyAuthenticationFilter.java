package com.sportsvenue.common.auth.support;

import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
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
import java.util.List;

/**
 * 服务间内部接口共享密钥认证过滤器：
 * 仅用于各微服务保护 {@code /internal/**} 安全过滤链，校验请求头 {@code X-Service-Key}，
 * 拒绝缺失、无效密钥或仅携带网关用户头的请求。
 *
 * <p>本类不标注 @Component，由 {@link com.sportsvenue.common.auth.config.ServiceSecurityAutoConfiguration} 手动装配进过滤链。</p>
 */
public class ServiceKeyAuthenticationFilter extends OncePerRequestFilter {

    private static final String INTERNAL_SERVICE_PRINCIPAL = "internal-service";
    private static final String INTERNAL_SERVICE_AUTHORITY = "ROLE_INTERNAL_SERVICE";
    private static final String INVALID_SERVICE_KEY_CODE = "AUTH_INVALID_SERVICE_KEY";
    private static final String INVALID_SERVICE_KEY_MESSAGE = "服务间共享密钥缺失或无效";

    private final ServiceKeyVerifier serviceKeyVerifier;
    private final SecurityErrorResponseWriter errorResponseWriter;

    public ServiceKeyAuthenticationFilter(
            ServiceKeyVerifier serviceKeyVerifier,
            SecurityErrorResponseWriter errorResponseWriter
    ) {
        this.serviceKeyVerifier = serviceKeyVerifier;
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String providedKey = request.getHeader(ServiceKeyVerifier.HEADER_NAME);
        if (!serviceKeyVerifier.matches(providedKey)) {
            SecurityContextHolder.clearContext();
            errorResponseWriter.write(
                    response,
                    HttpStatus.UNAUTHORIZED,
                    INVALID_SERVICE_KEY_CODE,
                    INVALID_SERVICE_KEY_MESSAGE
            );
            return;
        }

        UsernamePasswordAuthenticationToken authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        INTERNAL_SERVICE_PRINCIPAL,
                        null,
                        List.of(new SimpleGrantedAuthority(INTERNAL_SERVICE_AUTHORITY))
                );

        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);

        filterChain.doFilter(request, response);
    }
}
