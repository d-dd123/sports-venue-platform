package com.sportsvenue.gateway.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * 网关调用 user-service 内部授权接口的客户端配置属性。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "gateway.auth")
public class GatewayAuthClientProperties {

    @NotBlank
    private String userServiceBaseUrl;

    @NotNull
    private Duration timeout = Duration.ofSeconds(3);
}
