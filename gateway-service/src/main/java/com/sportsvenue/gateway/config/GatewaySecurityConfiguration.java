package com.sportsvenue.gateway.config;

import com.sportsvenue.common.auth.verifier.GatewayAuthProperties;
import com.sportsvenue.common.auth.verifier.GatewayKeyVerifier;
import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

/**
 * 网关共享来源密钥、内部服务调用密钥与 WebClient 配置：
 * 启动时即校验 {@code security.gateway.gateway-key} 与 {@code security.internal.service-key} 长度符合安全基线。
 */
@Configuration
@EnableConfigurationProperties({
        GatewayAuthProperties.class,
        InternalServiceProperties.class,
        GatewayAuthClientProperties.class
})
public class GatewaySecurityConfiguration {

    @Bean
    public GatewayKeyVerifier gatewayKeyVerifier(GatewayAuthProperties properties) {
        return GatewayKeyVerifier.fromSecret(properties.getGatewayKey());
    }

    @Bean
    public ServiceKeyVerifier serviceKeyVerifier(InternalServiceProperties properties) {
        return ServiceKeyVerifier.fromSecret(properties.getServiceKey());
    }

    @Bean
    public WebClient userServiceWebClient(
            WebClient.Builder builder,
            GatewayAuthClientProperties properties
    ) {
        HttpClient httpClient = HttpClient.create()
                .responseTimeout(properties.getTimeout());
        return builder
                .baseUrl(properties.getUserServiceBaseUrl())
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}
