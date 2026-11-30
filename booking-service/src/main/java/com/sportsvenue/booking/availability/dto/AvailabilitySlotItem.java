package com.sportsvenue.booking.availability.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 单个 60 分钟时间片的最终报价与实时可预约状态。
 */
public record AvailabilitySlotItem(
        String startTime,
        String endTime,
        Instant slotStartAtUtc,
        Instant slotEndAtUtc,
        BigDecimal unitAmount,
        String status,
        String unavailableReason
) {
}
