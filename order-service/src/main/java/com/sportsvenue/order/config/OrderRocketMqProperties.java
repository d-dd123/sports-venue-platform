package com.sportsvenue.order.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * order-service RocketMQ 5.x Outbox 投递配置。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "order.rocketmq")
public class OrderRocketMqProperties {

    private boolean enabled = true;
    private String nameServer = "localhost:9876";
    private String producerGroup = "order-service-outbox-producer";
    private String topic = "sports-venue-order-events";
    private int sendMsgTimeoutMs = 3000;
    private long pollIntervalMs = 2000L;
    private int batchSize = 50;
    private int maxBatchesPerRun = 20;
    private int maxAttempts = 10;
    private long sendingTimeoutSeconds = 60L;
}
