package com.sportsvenue.venue.schedule.dto;

import com.sportsvenue.venue.schedule.entity.SpecialDateRuleEntity;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 特殊日期规则响应项，对应 OpenAPI 的 SpecialDateRuleItem。
 */
public record SpecialDateRuleItem(
        String specialRuleId,
        String venueId,
        LocalDate businessDate,
        boolean isOpen,
        String openTime,
        String closeTime,
        String remark
) {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    public static SpecialDateRuleItem from(SpecialDateRuleEntity entity) {
        boolean open = entity.getIsOpen() != null && entity.getIsOpen() == 1;
        return new SpecialDateRuleItem(
                entity.getSpecialRuleId().toString(),
                entity.getVenueId().toString(),
                entity.getBusinessDate(),
                open,
                entity.getOpenTime() == null ? null : entity.getOpenTime().format(TIME_FORMATTER),
                entity.getCloseTime() == null ? null : entity.getCloseTime().format(TIME_FORMATTER),
                entity.getRemark() == null ? "" : entity.getRemark()
        );
    }
}
