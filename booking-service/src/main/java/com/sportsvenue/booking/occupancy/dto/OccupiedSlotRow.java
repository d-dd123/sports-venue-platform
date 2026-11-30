package com.sportsvenue.booking.occupancy.dto;

import java.time.LocalDateTime;

/**
 * 批量占用查询返回行，仅包含场地 ID 与已占用 60 分钟时间片 UTC 起点。
 */
public record OccupiedSlotRow(Long courtId, LocalDateTime slotStartAtUtc) {
}
