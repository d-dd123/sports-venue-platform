package com.sportsvenue.user.auth.session;

public class RefreshSessionUnavailableException extends RuntimeException {

    public RefreshSessionUnavailableException() {
        super("认证会话暂时不可用");
    }
}