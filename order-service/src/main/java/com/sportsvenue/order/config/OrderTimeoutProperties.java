package com.sportsvenue.order.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 订单定时超时关单配置。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "order.timeout")
public class OrderTimeoutProperties {

    private boolean enabled = true;
    private long scanIntervalMs = 5000L;
    private int batchSize = 50;
}
