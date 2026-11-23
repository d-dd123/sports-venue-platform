package com.sportsvenue.user.security.password;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * 密码摘要与校验组件：统一采用 BCrypt cost 10，并强制限制密码 UTF-8 长度不超过 72 字节。
 */
@Component
public class PasswordHasher {

    private static final int BCRYPT_STRENGTH = 10;
    private static final int MIN_PASSWORD_CODE_POINTS = 8;
    private static final int MAX_PASSWORD_UTF8_BYTES = 72;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(BCRYPT_STRENGTH);

    /**
     * 对符合长度要求的明文密码生成 BCrypt 摘要。
     */
    public String hash(String password) {
        if (password == null
                || password.codePointCount(0, password.length()) < MIN_PASSWORD_CODE_POINTS
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_UTF8_BYTES) {
            throw new IllegalArgumentException("密码长度不符合要求");
        }
        return encoder.encode(password);
    }

    /**
     * 校验明文密码是否与已存储的 BCrypt 摘要匹配；超过 72 UTF-8 字节直接判定不匹配，避免截断误判。
     */
    public boolean matches(String rawPassword, String encodedPassword) {
        if (rawPassword == null
                || encodedPassword == null
                || encodedPassword.isBlank()
                || rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_UTF8_BYTES) {
            return false;
        }
        return encoder.matches(rawPassword, encodedPassword);
    }
}