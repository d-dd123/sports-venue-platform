package com.sportsvenue.order.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 订单历史幂等表与发件箱定时清理配置。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "order.cleanup")
public class OrderCleanupProperties {

    private boolean enabled = true;
    private long fixedDelayMs = 3_600_000L;
    private long initialDelayMs = 60_000L;
    private int batchSize = 500;
    private int maxBatchesPerRun = 20;
    private int outboxRetentionDays = 14;
}
