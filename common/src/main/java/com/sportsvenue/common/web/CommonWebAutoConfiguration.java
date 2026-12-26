package com.sportsvenue.common.web;

import com.sportsvenue.common.exception.BusinessException;
import com.sportsvenue.common.response.ApiResult;
import jakarta.validation.ConstraintViolationException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClient;

/**
 * Servlet 微服务共用的全局 Web 基础设施自动配置：
 * 1) 自动注册 {@link ApiExceptionHandler}，统一将参数校验与 {@link BusinessException} 转换为 {@link ApiResult} 失败响应；
 * 2) 自动注册最高优先级 {@link RequestIdServletFilter}，提取/生成 {@code X-Request-Id} 并注入 MDC 与响应头；
 * 3) 自动为所有 {@link RestClient.Builder} 挂接 {@link RequestIdClientHttpRequestInterceptor}，透传跨服务请求标识。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({RestControllerAdvice.class, ConstraintViolationException.class})
public class CommonWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ApiExceptionHandler apiExceptionHandler() {
        return new ApiExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean(name = "requestIdServletFilterRegistration")
    public FilterRegistrationBean<RequestIdServletFilter> requestIdServletFilterRegistration() {
        FilterRegistrationBean<RequestIdServletFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new RequestIdServletFilter());
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.setName("requestIdServletFilter");
        return registration;
    }

    @Bean
    @ConditionalOnClass(RestClient.class)
    @ConditionalOnMissingBean(name = "requestIdRestClientCustomizer")
    public RestClientCustomizer requestIdRestClientCustomizer() {
        RequestIdClientHttpRequestInterceptor interceptor = new RequestIdClientHttpRequestInterceptor();
        return builder -> builder.requestInterceptor(interceptor);
    }
}
