package com.sportsvenue.gateway.config;

import com.sportsvenue.common.auth.verifier.GatewayAuthProperties;
import com.sportsvenue.common.auth.verifier.GatewayKeyVerifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 网关共享来源密钥校验配置：确保启动时即验证 {@code security.gateway.gateway-key} 长度符合安全基线。
 */
@Configuration
@EnableConfigurationProperties(GatewayAuthProperties.class)
public class GatewaySecurityConfiguration {

    @Bean
    public GatewayKeyVerifier gatewayKeyVerifier(GatewayAuthProperties properties) {
        return GatewayKeyVerifier.fromSecret(properties.getGatewayKey());
    }
}
