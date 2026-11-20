package com.sportsvenue.user.registration.exception;

public class PhoneAlreadyRegisteredException extends RuntimeException {

    public PhoneAlreadyRegisteredException() {
        super("手机号已注册");
    }
}