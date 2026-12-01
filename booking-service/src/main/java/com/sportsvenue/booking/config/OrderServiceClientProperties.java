package com.sportsvenue.booking.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "booking.order-service")
public class OrderServiceClientProperties {

    private String baseUrl = "http://localhost:8084";
    private Duration timeout = Duration.ofSeconds(5);
}
