package com.sportsvenue.venue.discovery.dto;

import com.sportsvenue.venue.court.dto.CourtSummary;
import com.sportsvenue.venue.pricing.dto.PriceRuleItem;
import com.sportsvenue.venue.schedule.dto.ScheduleRuleItem;
import com.sportsvenue.venue.schedule.dto.SpecialDateRuleItem;
import com.sportsvenue.venue.venue.dto.VenueSummary;

import java.util.List;

/**
 * 场馆发现详情聚合视图，对应 OpenAPI 的 PublicVenueDetail。
 */
public record PublicVenueDetail(
        VenueSummary venue,
        List<CourtSummary> courts,
        List<ScheduleRuleItem> schedules,
        List<SpecialDateRuleItem> specialDates,
        List<PriceRuleItem> priceRules
) {
}
