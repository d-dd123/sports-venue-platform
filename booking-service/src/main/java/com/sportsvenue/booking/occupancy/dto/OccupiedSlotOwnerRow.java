package com.sportsvenue.booking.occupancy.dto;

import java.time.LocalDateTime;

/**
 * 已占时间片与占座归属用户的轻量只读投影，用于热点抢单前置过滤与按需回填短缓存。
 */
public record OccupiedSlotOwnerRow(
        Long courtId,
        LocalDateTime slotStartAtUtc,
        Long ownerUserId,
        String occupancyStatus,
        LocalDateTime holdExpiresAt
) {
}
