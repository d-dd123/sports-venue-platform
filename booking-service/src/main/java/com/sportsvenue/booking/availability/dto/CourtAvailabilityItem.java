package com.sportsvenue.booking.availability.dto;

import java.util.List;

/**
 * 单个场地在目标营业日的时间片可用性汇总。
 */
public record CourtAvailabilityItem(
        String courtId,
        String courtCode,
        String sportType,
        List<AvailabilitySlotItem> slots
) {
}
