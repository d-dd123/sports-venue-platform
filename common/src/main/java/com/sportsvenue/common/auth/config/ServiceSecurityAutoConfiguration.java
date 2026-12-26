package com.sportsvenue.common.auth.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.common.auth.support.GatewayHeaderAuthenticationFilter;
import com.sportsvenue.common.auth.support.SecurityApiExceptionHandler;
import com.sportsvenue.common.auth.support.SecurityErrorResponseWriter;
import com.sportsvenue.common.auth.support.ServiceKeyAuthenticationFilter;
import com.sportsvenue.common.auth.verifier.GatewayAuthProperties;
import com.sportsvenue.common.auth.verifier.GatewayKeyVerifier;
import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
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
 * Servlet 微服务共用的 Spring Security 自动配置：
 * 自动装配两条隔离的无状态安全过滤链与密钥校验器：
 * 1) {@code @Order(1)} {@code /internal/**} 独立 {@code X-Service-Key} 过滤链（不信任网关用户头）；
 * 2) {@code @Order(2)} 对外 {@code /api/**} 的 {@code X-Gateway-Key} 来源校验与 {@code X-User-*} 身份头解析过滤链，
 *    支持各业务服务通过 {@link ApiAuthorizationCustomizer} 声明自己的公开或定制路由规则。
 */
@AutoConfiguration(beforeName = "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({SecurityFilterChain.class, HttpSecurity.class})
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({GatewayAuthProperties.class, InternalServiceProperties.class})
public class ServiceSecurityAutoConfiguration {

    private static final String ROLE_INTERNAL_SERVICE = "INTERNAL_SERVICE";
    private static final String ROLE_PLATFORM_ADMIN = "PLATFORM_ADMIN";

    @Bean
    @ConditionalOnMissingBean
    public GatewayKeyVerifier gatewayKeyVerifier(GatewayAuthProperties properties) {
        return GatewayKeyVerifier.fromSecret(properties.getGatewayKey());
    }

    @Bean
    @ConditionalOnMissingBean
    public ServiceKeyVerifier serviceKeyVerifier(InternalServiceProperties properties) {
        return ServiceKeyVerifier.fromSecret(properties.getServiceKey());
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityErrorResponseWriter securityErrorResponseWriter(ObjectMapper objectMapper) {
        return new SecurityErrorResponseWriter(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public SecurityApiExceptionHandler securityApiExceptionHandler() {
        return new SecurityApiExceptionHandler();
    }

    /**
     * 服务间内部接口安全过滤链：仅匹配 /internal/**，强制校验 X-Service-Key，不信任网关用户头。
     */
    @Bean
    @Order(1)
    public SecurityFilterChain internalSecurityFilterChain(
            HttpSecurity http,
            ServiceKeyVerifier serviceKeyVerifier,
            SecurityErrorResponseWriter errorResponseWriter
    ) throws Exception {
        ServiceKeyAuthenticationFilter serviceKeyFilter =
                new ServiceKeyAuthenticationFilter(serviceKeyVerifier, errorResponseWriter);

        return http
                .securityMatcher("/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .authorizeHttpRequests(authorize -> authorize
                        .anyRequest().hasRole(ROLE_INTERNAL_SERVICE)
                )
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .authenticationEntryPoint((request, response, authException) ->
                                errorResponseWriter.write(
                                        response,
                                        HttpStatus.UNAUTHORIZED,
                                        "AUTH_INVALID_SERVICE_KEY",
                                        "服务间共享密钥缺失或无效"
                                )
                        )
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                errorResponseWriter.write(
                                        response,
                                        HttpStatus.FORBIDDEN,
                                        "FORBIDDEN",
                                        "无权访问服务间内部接口"
                                )
                        )
                )
                .addFilterBefore(serviceKeyFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /**
     * 对外接口与健康检查默认安全过滤链：校验网关来源并解析 X-User-* 头，通过 {@link ApiAuthorizationCustomizer} 扩展各服务公开路由。
     */
    @Bean
    @Order(2)
    public SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            GatewayKeyVerifier gatewayKeyVerifier,
            SecurityErrorResponseWriter errorResponseWriter,
            ObjectProvider<ApiAuthorizationCustomizer> customizers
    ) throws Exception {
        GatewayHeaderAuthenticationFilter gatewayHeaderFilter =
                new GatewayHeaderAuthenticationFilter(gatewayKeyVerifier, errorResponseWriter);

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .authorizeHttpRequests(authorize -> {
                    authorize.requestMatchers(
                            HttpMethod.GET,
                            "/actuator/health",
                            "/actuator/info",
                            "/actuator/metrics",
                            "/actuator/metrics/**"
                    ).permitAll();
                    customizers.orderedStream().forEach(customizer -> customizer.customize(authorize));
                    authorize.requestMatchers("/api/admin/**").hasRole(ROLE_PLATFORM_ADMIN);
                    authorize.anyRequest().authenticated();
                })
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
                .addFilterBefore(gatewayHeaderFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
