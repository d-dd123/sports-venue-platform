package com.sportsvenue.booking.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "booking.compensation")
public class BookingCompensationProperties {

    private boolean enabled = true;
    private long pollIntervalMs = 5000L;
    private long reconcileIntervalMs = 30000L;
    private int maxAttempts = 8;
    private long orderCreateGraceSeconds = 60L;
    private long orderRefundGraceSeconds = 60L;
    private long stalePendingSeconds = 60L;
    private long taskLeaseSeconds = 60L;
}
