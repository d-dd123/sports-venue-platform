package com.sportsvenue.user.auth.exception;

public class UserRoleUnavailableException extends RuntimeException {

    public UserRoleUnavailableException() {
        super("普通用户角色未配置或不可用");
    }
}