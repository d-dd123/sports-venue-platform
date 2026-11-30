package com.sportsvenue.booking.availability.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 场馆实时可预约时间片查询响应，对应 OpenAPI 的 VenueAvailabilityResponse。
 */
public record VenueAvailabilityResponse(
        String venueId,
        String venueName,
        String venueStatus,
        String zoneId,
        LocalDate businessDate,
        boolean isOpen,
        String openTime,
        String closeTime,
        boolean isSpecialDate,
        String scheduleRemark,
        List<CourtAvailabilityItem> courts
) {
}
