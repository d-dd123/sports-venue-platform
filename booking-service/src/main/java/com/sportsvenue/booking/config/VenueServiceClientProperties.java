package com.sportsvenue.booking.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * booking-service 调用 venue-service 内部接口的客户端配置属性。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "booking.venue-service")
public class VenueServiceClientProperties {

    @NotBlank
    private String baseUrl;

    @NotNull
    private Duration timeout = Duration.ofSeconds(5);
}
