package com.sportsvenue.user.auth.config;

import com.sportsvenue.common.auth.config.ApiAuthorizationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/**
 * user-service 路由授权定制配置：
 * 安全过滤链、密钥校验器与 @CurrentUser 解析器均由 {@code common.auth.config} 自动装配，
 * 此处仅声明 user-service 自身需要匿名放行的公开认证接口。
 */
@Configuration
public class SecurityConfiguration {

    @Bean
    public ApiAuthorizationCustomizer userApiAuthorizationCustomizer() {
        return authorize -> authorize.requestMatchers(
                HttpMethod.POST,
                "/api/users",
                "/api/auth/sessions",
                "/api/auth/tokens/refresh"
        ).permitAll();
    }
}
