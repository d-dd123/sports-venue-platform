package com.sportsvenue.venue.schedule.dto;

import com.sportsvenue.venue.schedule.entity.BusinessScheduleRuleEntity;

import java.time.format.DateTimeFormatter;

/**
 * 常规星期营业排期项，对应 OpenAPI 的 ScheduleRuleItem。
 */
public record ScheduleRuleItem(
        String scheduleId,
        String venueId,
        int weekday,
        boolean isOpen,
        String openTime,
        String closeTime
) {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    public static ScheduleRuleItem from(BusinessScheduleRuleEntity entity) {
        boolean open = entity.getIsOpen() != null && entity.getIsOpen() == 1;
        return new ScheduleRuleItem(
                entity.getScheduleId().toString(),
                entity.getVenueId().toString(),
                entity.getWeekday(),
                open,
                entity.getOpenTime() == null ? null : entity.getOpenTime().format(TIME_FORMATTER),
                entity.getCloseTime() == null ? null : entity.getCloseTime().format(TIME_FORMATTER)
        );
    }
}
