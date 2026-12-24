package com.sportsvenue.booking.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * booking-service RocketMQ 5.x 订单事件消费配置。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "booking.rocketmq")
public class BookingRocketMqProperties {

    private boolean enabled = true;
    private String nameServer = "localhost:9876";
    private String consumerGroup = "booking-service-order-event-consumer";
    private String topic = "sports-venue-order-events";
    private int consumeThreadMin = 2;
    private int consumeThreadMax = 8;
    private long reconnectIntervalMs = 10000L;
}
