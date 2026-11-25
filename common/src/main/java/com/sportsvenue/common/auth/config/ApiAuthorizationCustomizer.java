package com.sportsvenue.common.auth.config;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;

/**
 * 业务服务公开/自定义路由授权扩展点：
 * 各微服务只需声明一个该接口的 Bean，即可向公共 {@link ServiceSecurityAutoConfiguration} 注册自身需要放行或特殊授权的路径规则，
 * 无需重复编写 {@code SecurityFilterChain} 模板代码。
 */
@FunctionalInterface
public interface ApiAuthorizationCustomizer {

    void customize(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry authorize
    );
}
