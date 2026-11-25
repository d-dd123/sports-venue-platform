package com.sportsvenue.common.auth.context;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 在 Controller 方法参数上注入当前请求已认证的 {@link AuthenticatedUser}。
 * 由 {@link com.sportsvenue.common.auth.support.CurrentUserArgumentResolver} 从 Spring Security 的 SecurityContextHolder 提取，
 * 避免业务代码直接信任客户端传入的用户标识。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUser {
}
