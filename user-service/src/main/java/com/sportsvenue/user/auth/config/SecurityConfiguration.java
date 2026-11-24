package com.sportsvenue.user.auth.config;

import com.sportsvenue.user.auth.service.AccessTokenAuthService;
import com.sportsvenue.user.auth.support.JwtAuthenticationFilter;
import com.sportsvenue.user.auth.support.SecurityErrorResponseWriter;
import com.sportsvenue.user.role.constant.RoleCode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Spring Security 核心安全配置：
 * 统一配置无状态安全过滤链、JWT 认证过滤器、公开与受保护路由授权规则以及 401/403 统一响应入口。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

    private final AccessTokenAuthService accessTokenAuthService;
    private final SecurityErrorResponseWriter errorResponseWriter;

    public SecurityConfiguration(
            AccessTokenAuthService accessTokenAuthService,
            SecurityErrorResponseWriter errorResponseWriter
    ) {
        this.accessTokenAuthService = accessTokenAuthService;
        this.errorResponseWriter = errorResponseWriter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        JwtAuthenticationFilter jwtAuthenticationFilter =
                new JwtAuthenticationFilter(accessTokenAuthService, errorResponseWriter);

        return http
                // 无状态 REST API（Bearer JWT），关闭基于 Session/Cookie 的表单、Basic 与 CSRF 机制
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                // 统一请求认证与角色授权入口
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/users",
                                "/api/auth/sessions",
                                "/api/auth/tokens/refresh"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/info"
                        ).permitAll()
                        .requestMatchers("/api/admin/**").hasRole(RoleCode.PLATFORM_ADMIN)
                        .anyRequest().authenticated()
                )
                // 未认证（401）与角色不足（403）统一输出 ApiResult JSON
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint((request, response, authException) ->
                                errorResponseWriter.write(
                                        response,
                                        HttpStatus.UNAUTHORIZED,
                                        "AUTH_INVALID_TOKEN",
                                        "访问令牌无效或已过期"
                                )
                        )
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                errorResponseWriter.write(
                                        response,
                                        HttpStatus.FORBIDDEN,
                                        "FORBIDDEN",
                                        "当前账号无权访问该资源"
                                )
                        )
                )
                // 在用户名密码过滤器之前挂载自定义 JWT 认证过滤器
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
