package com.sportsvenue.booking.shared.support;

import com.sportsvenue.booking.shared.exception.BookingServiceUnavailableException;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenuePriceRulePayload;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenueRuleCourtPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 场馆时间片切分与方案 2 报价解析共享组件（供可预约查询与预约创建共用）。
 */
@Component
public class VenueSlotPricingSupport {

    private static final Logger log = LoggerFactory.getLogger(VenueSlotPricingSupport.class);
    private static final DateTimeFormatter HH_MM_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    private static final String PRICE_SCOPE_COURT = "COURT";
    private static final String PRICE_SCOPE_SPORT_TYPE = "SPORT_TYPE";
    private static final String CALENDAR_SCOPE_SPECIAL_DATE = "SPECIAL_DATE";
    private static final String CALENDAR_SCOPE_WEEKLY = "WEEKLY";

    public ZoneId resolveZoneId(Long venueId, String rawZoneId) {
        try {
            return ZoneId.of(rawZoneId);
        } catch (DateTimeException | NullPointerException exception) {
            log.error("场馆时区配置无效，venueId={}，zoneId={}", venueId, rawZoneId);
            throw new BookingServiceUnavailableException("场馆时区配置异常");
        }
    }

    public LocalTime parseHourMinute(String value, String fieldLabel) {
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException | NullPointerException exception) {
            throw new BookingServiceUnavailableException(fieldLabel + "格式异常");
        }
    }

    public String formatHourMinute(LocalTime time) {
        return time.format(HH_MM_FORMATTER);
    }

    public List<RawHourlySlot> sliceHourlySlots(
            LocalDate businessDate,
            ZoneId venueZone,
            LocalTime openTime,
            LocalTime closeTime
    ) {
        if (!openTime.isBefore(closeTime)) {
            return List.of();
        }
        int openHour = openTime.getHour();
        int closeHour = closeTime.getHour();
        List<RawHourlySlot> slots = new ArrayList<>(Math.max(0, closeHour - openHour));
        for (int hour = openHour; hour < closeHour; hour += 1) {
            LocalTime startLocal = LocalTime.of(hour, 0);
            LocalTime endLocal = LocalTime.of(hour + 1, 0);
            ZonedDateTime startZoned = ZonedDateTime.of(businessDate, startLocal, venueZone);
            ZonedDateTime endZoned = startZoned.plusHours(1);
            slots.add(new RawHourlySlot(
                    startLocal.format(HH_MM_FORMATTER),
                    endLocal.format(HH_MM_FORMATTER),
                    startLocal,
                    endLocal,
                    startZoned.toInstant(),
                    endZoned.toInstant()
            ));
        }
        return slots;
    }

    public List<NormalizedPriceRule> normalizePriceRules(List<VenuePriceRulePayload> rawRules) {
        if (rawRules == null || rawRules.isEmpty()) {
            return List.of();
        }
        List<NormalizedPriceRule> normalized = new ArrayList<>(rawRules.size());
        for (VenuePriceRulePayload rule : rawRules) {
            LocalTime start = parseHourMinute(rule.startTime(), "价格规则开始时间");
            LocalTime end = parseHourMinute(rule.endTime(), "价格规则结束时间");
            BigDecimal amount = rule.amount() == null ? null : rule.amount().setScale(2, RoundingMode.HALF_UP);
            if (amount != null) {
                normalized.add(new NormalizedPriceRule(
                        rule.priceScope(),
                        rule.sportType(),
                        rule.courtId(),
                        rule.calendarScope(),
                        rule.weekday(),
                        rule.businessDate(),
                        start,
                        end,
                        amount
                ));
            }
        }
        return normalized;
    }

    /**
     * 按方案 2 优先级裁决最终生效单价：
     * 场地专属特殊日期 > 场地专属常规星期 > 项目默认特殊日期 > 项目默认常规星期。
     */
    public BigDecimal resolveEffectivePrice(
            VenueRuleCourtPayload court,
            LocalDate businessDate,
            int weekday,
            LocalTime slotStart,
            LocalTime slotEnd,
            List<NormalizedPriceRule> priceRules
    ) {
        BigDecimal matched = findFirstMatchingAmount(
                priceRules, PRICE_SCOPE_COURT, court.courtId(), null,
                CALENDAR_SCOPE_SPECIAL_DATE, null, businessDate, slotStart, slotEnd
        );
        if (matched != null) {
            return matched;
        }

        matched = findFirstMatchingAmount(
                priceRules, PRICE_SCOPE_COURT, court.courtId(), null,
                CALENDAR_SCOPE_WEEKLY, weekday, null, slotStart, slotEnd
        );
        if (matched != null) {
            return matched;
        }

        matched = findFirstMatchingAmount(
                priceRules, PRICE_SCOPE_SPORT_TYPE, null, court.sportType(),
                CALENDAR_SCOPE_SPECIAL_DATE, null, businessDate, slotStart, slotEnd
        );
        if (matched != null) {
            return matched;
        }

        return findFirstMatchingAmount(
                priceRules, PRICE_SCOPE_SPORT_TYPE, null, court.sportType(),
                CALENDAR_SCOPE_WEEKLY, weekday, null, slotStart, slotEnd
        );
    }

    private BigDecimal findFirstMatchingAmount(
            List<NormalizedPriceRule> priceRules,
            String priceScope,
            String courtId,
            String sportType,
            String calendarScope,
            Integer weekday,
            LocalDate businessDate,
            LocalTime slotStart,
            LocalTime slotEnd
    ) {
        for (NormalizedPriceRule rule : priceRules) {
            if (!Objects.equals(rule.priceScope(), priceScope)
                    || !Objects.equals(rule.calendarScope(), calendarScope)) {
                continue;
            }
            if (PRICE_SCOPE_COURT.equals(priceScope) && !Objects.equals(rule.courtId(), courtId)) {
                continue;
            }
            if (PRICE_SCOPE_SPORT_TYPE.equals(priceScope) && !Objects.equals(rule.sportType(), sportType)) {
                continue;
            }
            if (CALENDAR_SCOPE_WEEKLY.equals(calendarScope) && !Objects.equals(rule.weekday(), weekday)) {
                continue;
            }
            if (CALENDAR_SCOPE_SPECIAL_DATE.equals(calendarScope) && !Objects.equals(rule.businessDate(), businessDate)) {
                continue;
            }
            if (!rule.startTime().isAfter(slotStart) && !rule.endTime().isBefore(slotEnd)) {
                return rule.amount();
            }
        }
        return null;
    }

    public record RawHourlySlot(
            String startTimeText,
            String endTimeText,
            LocalTime startLocalTime,
            LocalTime endLocalTime,
            Instant slotStartAtUtc,
            Instant slotEndAtUtc
    ) {
    }

    public record NormalizedPriceRule(
            String priceScope,
            String sportType,
            String courtId,
            String calendarScope,
            Integer weekday,
            LocalDate businessDate,
            LocalTime startTime,
            LocalTime endTime,
            BigDecimal amount
    ) {
    }
}
