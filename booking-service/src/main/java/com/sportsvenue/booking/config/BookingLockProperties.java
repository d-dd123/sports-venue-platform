package com.sportsvenue.booking.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "booking.lock")
public class BookingLockProperties {

    private long ttlSeconds = 30L;
}
