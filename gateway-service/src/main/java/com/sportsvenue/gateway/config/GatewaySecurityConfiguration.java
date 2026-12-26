package com.sportsvenue.gateway.config;

import com.sportsvenue.common.auth.verifier.GatewayAuthProperties;
import com.sportsvenue.common.auth.verifier.GatewayKeyVerifier;
import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import io.netty.channel.ChannelOption;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.time.Duration;

/**
 * 网关共享来源密钥、内部服务调用密钥与 WebClient 配置：
 * 启动时即校验 {@code security.gateway.gateway-key} 与 {@code security.internal.service-key} 长度符合安全基线。
 */
@Configuration
@EnableConfigurationProperties({
        GatewayAuthProperties.class,
        InternalServiceProperties.class,
        GatewayAuthClientProperties.class,
        GatewayRateLimitProperties.class
})
public class GatewaySecurityConfiguration {

    private static final int AUTH_CLIENT_CONNECT_TIMEOUT_MS = 2000;
    private static final int AUTH_CLIENT_MAX_CONNECTIONS = 64;
    private static final Duration AUTH_CLIENT_MAX_IDLE_TIME = Duration.ofSeconds(30);
    private static final Duration AUTH_CLIENT_MAX_LIFE_TIME = Duration.ofMinutes(5);
    private static final Duration AUTH_CLIENT_EVICTION_INTERVAL = Duration.ofSeconds(15);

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
        ConnectionProvider connectionProvider = ConnectionProvider.builder("gateway-user-authz")
                .maxConnections(AUTH_CLIENT_MAX_CONNECTIONS)
                .maxIdleTime(AUTH_CLIENT_MAX_IDLE_TIME)
                .maxLifeTime(AUTH_CLIENT_MAX_LIFE_TIME)
                .evictInBackground(AUTH_CLIENT_EVICTION_INTERVAL)
                .build();
        HttpClient httpClient = HttpClient.create(connectionProvider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, AUTH_CLIENT_CONNECT_TIMEOUT_MS)
                .responseTimeout(properties.getTimeout());
        return builder
                .baseUrl(properties.getUserServiceBaseUrl())
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}
