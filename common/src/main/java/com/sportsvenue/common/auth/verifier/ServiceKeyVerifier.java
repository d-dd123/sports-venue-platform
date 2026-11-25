package com.sportsvenue.common.auth.verifier;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 服务间内部调用共享密钥（X-Service-Key）校验器。
 * 强制要求密钥不少于 32 个 UTF-8 字节，并使用常量时间摘要比较防止时序侧信道攻击。
 */
public final class ServiceKeyVerifier {

    public static final String HEADER_NAME = "X-Service-Key";
    private static final int MIN_SERVICE_KEY_UTF8_BYTES = 32;

    private final byte[] expectedKeyBytes;

    private ServiceKeyVerifier(byte[] expectedKeyBytes) {
        this.expectedKeyBytes = expectedKeyBytes.clone();
    }

    /**
     * 校验密钥长度并构建 {@link ServiceKeyVerifier} 实例。
     */
    public static ServiceKeyVerifier fromSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("security.internal.service-key 不能为空");
        }
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SERVICE_KEY_UTF8_BYTES) {
            throw new IllegalStateException("security.internal.service-key 至少需要 32 个 UTF-8 字节");
        }
        return new ServiceKeyVerifier(keyBytes);
    }

    /**
     * 使用常量时间比对请求头传入的密钥是否与本地配置的共享密钥一致。
     */
    public boolean matches(String providedKey) {
        if (providedKey == null || providedKey.isEmpty()) {
            return false;
        }
        byte[] providedBytes = providedKey.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedKeyBytes, providedBytes);
    }
}
