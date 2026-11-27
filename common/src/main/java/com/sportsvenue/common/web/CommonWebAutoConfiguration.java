package com.sportsvenue.common.web;

import com.sportsvenue.common.exception.BusinessException;
import com.sportsvenue.common.response.ApiResult;
import jakarta.validation.ConstraintViolationException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Servlet 微服务共用的全局异常处理器自动配置：
 * 自动注册 {@link ApiExceptionHandler}，统一将参数校验与 {@link BusinessException}
 * 转换为 {@link ApiResult} 失败响应。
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
}
