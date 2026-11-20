package com.sportsvenue.user.registration.support;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.HexFormat;

@Component
public class DefaultNicknameGenerator {

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        byte[] bytes = new byte[4];
        random.nextBytes(bytes);
        return "用户" + HexFormat.of().formatHex(bytes);
    }
}