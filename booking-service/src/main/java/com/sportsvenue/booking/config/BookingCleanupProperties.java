package com.sportsvenue.booking.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 预约历史幂等表与收件箱定时清理配置。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "booking.cleanup")
public class BookingCleanupProperties {

    private boolean enabled = true;
    private long fixedDelayMs = 3_600_000L;
    private long initialDelayMs = 60_000L;
    private int batchSize = 500;
    private int maxBatchesPerRun = 20;
    private int inboxRetentionDays = 30;
}
