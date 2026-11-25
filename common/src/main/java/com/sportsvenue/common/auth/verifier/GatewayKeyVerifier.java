package com.sportsvenue.common.auth.verifier;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 网关来源共享密钥（X-Gateway-Key）校验器。
 * 强制要求密钥不少于 32 个 UTF-8 字节，并使用常量时间摘要比较防止时序侧信道攻击。
 */
public final class GatewayKeyVerifier {

    private static final int MIN_GATEWAY_KEY_UTF8_BYTES = 32;

    private final byte[] expectedKeyBytes;

    private GatewayKeyVerifier(byte[] expectedKeyBytes) {
        this.expectedKeyBytes = expectedKeyBytes.clone();
    }

    /**
     * 校验密钥长度并构建 {@link GatewayKeyVerifier} 实例。
     */
    public static GatewayKeyVerifier fromSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("security.gateway.gateway-key 不能为空");
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_GATEWAY_KEY_UTF8_BYTES) {
            throw new IllegalStateException("security.gateway.gateway-key 至少需要 32 个 UTF-8 字节");
        }
        return new GatewayKeyVerifier(keyBytes);
    }

    /**
     * 使用常量时间比对请求头传入的网关密钥是否与本地配置一致。
     */
    public boolean matches(String providedKey) {
        if (providedKey == null || providedKey.isEmpty()) {
            return false;
        }
        byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedKeyBytes, providedBytes);
    }
}
