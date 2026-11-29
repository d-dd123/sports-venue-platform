package com.sportsvenue.venue.pricing.dto;

import com.sportsvenue.venue.pricing.entity.PriceRuleEntity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 价格规则响应项，对应 OpenAPI 的 PriceRuleItem。
 */
public record PriceRuleItem(
        String priceRuleId,
        String venueId,
        String priceScope,
        String sportType,
        String courtId,
        String calendarScope,
        Integer weekday,
        LocalDate businessDate,
        String startTime,
        String endTime,
        BigDecimal amount
) {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    public static PriceRuleItem from(PriceRuleEntity entity) {
        return new PriceRuleItem(
                entity.getPriceRuleId().toString(),
                entity.getVenueId().toString(),
                entity.getPriceScope(),
                entity.getSportType(),
                entity.getCourtId() == null ? null : entity.getCourtId().toString(),
                entity.getCalendarScope(),
                entity.getWeekday(),
                entity.getBusinessDate(),
                entity.getStartTime().format(TIME_FORMATTER),
                entity.getEndTime().format(TIME_FORMATTER),
                entity.getAmount().setScale(2, RoundingMode.UNNECESSARY)
        );
    }
}
