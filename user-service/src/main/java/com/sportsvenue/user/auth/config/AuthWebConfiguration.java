package com.sportsvenue.user.auth.config;

import com.sportsvenue.user.auth.support.CurrentUserArgumentResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 认证相关的 Spring MVC 配置：注册 {@link CurrentUserArgumentResolver}，
 * 使业务控制器可通过 @CurrentUser 直接获取 SecurityContextHolder 中的已认证用户上下文。
 */
@Configuration
public class AuthWebConfiguration implements WebMvcConfigurer {

    private final CurrentUserArgumentResolver currentUserArgumentResolver;

    public AuthWebConfiguration(CurrentUserArgumentResolver currentUserArgumentResolver) {
        this.currentUserArgumentResolver = currentUserArgumentResolver;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(currentUserArgumentResolver);
    }
}
