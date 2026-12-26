package com.sportsvenue.order.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * order-service 调用 user-service 内部接口的客户端配置属性，
 * 区分核心成员归属校验与非核心展示昵称补全的独立超时与并发舱壁。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "order.user-service")
public class UserServiceClientProperties {

    @NotBlank
    private String baseUrl = "http://localhost:8081";

    @NotNull
    private Duration timeout = Duration.ofSeconds(5);

    @NotNull
    private Duration profileConnectTimeout = Duration.ofSeconds(1);

    @NotNull
    private Duration profileReadTimeout = Duration.ofMillis(1500);

    @Min(1)
    private int profileMaxConcurrent = 16;
}
