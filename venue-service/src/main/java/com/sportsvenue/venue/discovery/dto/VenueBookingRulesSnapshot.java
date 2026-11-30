package com.sportsvenue.venue.discovery.dto;

import com.sportsvenue.venue.pricing.dto.PriceRuleItem;

import java.time.LocalDate;
import java.util.List;

/**
 * 内部接口返回的场馆指定营业日有效预约规则快照。
 */
public record VenueBookingRulesSnapshot(
        String venueId,
        String merchantId,
        String venueName,
        String zoneId,
        String venueStatus,
        List<String> sportTypes,
        LocalDate businessDate,
        boolean isOpen,
        String openTime,
        String closeTime,
        boolean isSpecialDate,
        String scheduleRemark,
        List<BookingRuleCourt> courts,
        List<PriceRuleItem> priceRules
) {
}
