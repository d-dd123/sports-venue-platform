package com.sportsvenue.user.security.jwt;

import io.jsonwebtoken.security.Keys;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Base64;
import javax.crypto.SecretKey;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfiguration {

    @Bean
    public SecretKey jwtSigningKey(JwtProperties properties) {
        final byte[] keyBytes;

        try {
            keyBytes = Base64.getDecoder().decode(properties.getSecretBase64());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "security.jwt.secret-base64 必须是有效的 Base64 值");
        }

        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "security.jwt.secret-base64 解码后至少需要 32 字节");
        }

        return Keys.hmacShaKeyFor(keyBytes);
    }
}