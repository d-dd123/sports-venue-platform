package com.sportsvenue.venue.discovery.dto;

import com.sportsvenue.venue.court.dto.CourtSummary;

/**
 * 供预约规则快照使用的启用中场地精简视图。
 */
public record BookingRuleCourt(
        String courtId,
        String courtCode,
        String sportType
) {

    public static BookingRuleCourt from(CourtSummary court) {
        return new BookingRuleCourt(court.courtId(), court.courtCode(), court.sportType());
    }
}
