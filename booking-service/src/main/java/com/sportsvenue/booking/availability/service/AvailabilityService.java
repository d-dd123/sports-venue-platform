package com.sportsvenue.booking.availability.service;

import com.sportsvenue.booking.availability.constant.SlotAvailabilityStatus;
import com.sportsvenue.booking.availability.constant.SlotUnavailableReason;
import com.sportsvenue.booking.availability.dto.AvailabilitySlotItem;
import com.sportsvenue.booking.availability.dto.CourtAvailabilityItem;
import com.sportsvenue.booking.availability.dto.VenueAvailabilityResponse;
import com.sportsvenue.booking.availability.exception.BookingServiceUnavailableException;
import com.sportsvenue.booking.availability.exception.InvalidAvailabilityRequestException;
import com.sportsvenue.booking.availability.support.VenueRulesClient;
import com.sportsvenue.booking.availability.support.VenueRulesClient.VenueBookingRulesPayload;
import com.sportsvenue.booking.availability.support.VenueRulesClient.VenuePriceRulePayload;
import com.sportsvenue.booking.availability.support.VenueRulesClient.VenueRuleCourtPayload;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotRow;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 场馆实时可预约时间片查询服务：结合 venue-service 规则与 occupancy_slot 批量占用事实计算最终报价与状态。
 */
@Service
public class AvailabilityService {

    private static final Logger log = LoggerFactory.getLogger(AvailabilityService.class);
    private static final DateTimeFormatter HH_MM_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private static final String VENUE_STATUS_PAUSED = "PAUSED";
    private static final String PRICE_SCOPE_COURT = "COURT";
    private static final String PRICE_SCOPE_SPORT_TYPE = "SPORT_TYPE";
    private static final String CALENDAR_SCOPE_SPECIAL_DATE = "SPECIAL_DATE";
    private static final String CALENDAR_SCOPE_WEEKLY = "WEEKLY";
    private static final int MAX_ADVANCE_DAYS = 29;

    private final VenueRulesClient venueRulesClient;
    private final OccupancySlotMapper occupancySlotMapper;
    private final Clock clock;

    public AvailabilityService(
            VenueRulesClient venueRulesClient,
            OccupancySlotMapper occupancySlotMapper,
            Clock applicationClock
    ) {
        this.venueRulesClient = venueRulesClient;
        this.occupancySlotMapper = occupancySlotMapper;
        this.clock = applicationClock;
    }

    /**
     * 查询指定场馆在目标营业日的可用场地、60 分钟整点时间片、最终生效价格与实时占用状态。
     */
    public VenueAvailabilityResponse getVenueAvailability(
            Long venueId,
            LocalDate businessDate,
            String rawSportType
    ) {
        VenueBookingRulesPayload rules = venueRulesClient.getVenueBookingRules(venueId, businessDate);

        ZoneId venueZone = resolveZoneId(venueId, rules.zoneId());
        Instant nowUtc = Instant.now(clock);
        LocalDate venueToday = LocalDate.now(clock.withZone(venueZone));
        LocalDate maxDate = venueToday.plusDays(MAX_ADVANCE_DAYS);
        if (businessDate.isBefore(venueToday) || businessDate.isAfter(maxDate)) {
            throw new InvalidAvailabilityRequestException(
                    "仅支持查询 " + venueToday + " 至 " + maxDate + " 范围内的可预约时间片"
            );
        }

        String normalizedSportType = normalizeAndValidateSportType(rawSportType, rules.sportTypes());
        List<VenueRuleCourtPayload> candidateCourts = filterCourts(rules.courts(), normalizedSportType);

        if (!rules.isOpen() || rules.openTime() == null || rules.closeTime() == null) {
            List<CourtAvailabilityItem> emptyCourts = candidateCourts.stream()
                    .map(court -> new CourtAvailabilityItem(
                            court.courtId(),
                            court.courtCode(),
                            court.sportType(),
                            List.of()
                    ))
                    .toList();
            return new VenueAvailabilityResponse(
                    rules.venueId(),
                    rules.venueName(),
                    rules.venueStatus(),
                    rules.zoneId(),
                    businessDate,
                    false,
                    null,
                    null,
                    rules.isSpecialDate(),
                    rules.scheduleRemark(),
                    emptyCourts
            );
        }

        LocalTime openTime = parseHourMinute(rules.openTime(), "营业开始时间");
        LocalTime closeTime = parseHourMinute(rules.closeTime(), "营业结束时间");
        List<RawHourlySlot> rawSlots = sliceHourlySlots(businessDate, venueZone, openTime, closeTime);

        Map<Long, Set<Instant>> occupiedByCourt = loadOccupiedSlotsMap(candidateCourts, rawSlots);
        List<NormalizedPriceRule> priceRules = normalizePriceRules(rules.priceRules());
        int targetWeekday = businessDate.getDayOfWeek().getValue();
        boolean venuePaused = VENUE_STATUS_PAUSED.equals(rules.venueStatus());

        List<CourtAvailabilityItem> courtItems = new ArrayList<>(candidateCourts.size());
        for (VenueRuleCourtPayload court : candidateCourts) {
            Long courtIdLong = parseLongSafely(court.courtId());
            Set<Instant> courtOccupiedSlots = occupiedByCourt.getOrDefault(courtIdLong, Set.of());

            List<AvailabilitySlotItem> slots = new ArrayList<>(rawSlots.size());
            for (RawHourlySlot rawSlot : rawSlots) {
                BigDecimal unitAmount = resolveEffectivePrice(
                        court,
                        businessDate,
                        targetWeekday,
                        rawSlot.startLocalTime(),
                        rawSlot.endLocalTime(),
                        priceRules
                );

                final String status;
                final String unavailableReason;
                if (venuePaused) {
                    status = SlotAvailabilityStatus.UNAVAILABLE;
                    unavailableReason = SlotUnavailableReason.VENUE_PAUSED;
                } else if (!rawSlot.slotStartAtUtc().isAfter(nowUtc)) {
                    status = SlotAvailabilityStatus.UNAVAILABLE;
                    unavailableReason = SlotUnavailableReason.PAST_SLOT;
                } else if (unitAmount == null) {
                    status = SlotAvailabilityStatus.UNAVAILABLE;
                    unavailableReason = SlotUnavailableReason.NO_PRICE;
                } else if (courtOccupiedSlots.contains(rawSlot.slotStartAtUtc())) {
                    status = SlotAvailabilityStatus.BOOKED;
                    unavailableReason = null;
                } else {
                    status = SlotAvailabilityStatus.AVAILABLE;
                    unavailableReason = null;
                }

                slots.add(new AvailabilitySlotItem(
                        rawSlot.startTimeText(),
                        rawSlot.endTimeText(),
                        rawSlot.slotStartAtUtc(),
                        rawSlot.slotEndAtUtc(),
                        unitAmount,
                        status,
                        unavailableReason
                ));
            }

            courtItems.add(new CourtAvailabilityItem(
                    court.courtId(),
                    court.courtCode(),
                    court.sportType(),
                    slots
            ));
        }

        return new VenueAvailabilityResponse(
                rules.venueId(),
                rules.venueName(),
                rules.venueStatus(),
                rules.zoneId(),
                businessDate,
                true,
                openTime.format(HH_MM_FORMATTER),
                closeTime.format(HH_MM_FORMATTER),
                rules.isSpecialDate(),
                rules.scheduleRemark(),
                courtItems
        );
    }

    private Map<Long, Set<Instant>> loadOccupiedSlotsMap(
            List<VenueRuleCourtPayload> candidateCourts,
            List<RawHourlySlot> rawSlots
    ) {
        if (candidateCourts.isEmpty() || rawSlots.isEmpty()) {
            return Map.of();
        }

        List<Long> courtIds = candidateCourts.stream()
                .map(court -> parseLongSafely(court.courtId()))
                .toList();
        LocalDateTime startUtc = LocalDateTime.ofInstant(rawSlots.getFirst().slotStartAtUtc(), ZoneOffset.UTC);
        LocalDateTime endUtc = LocalDateTime.ofInstant(rawSlots.getLast().slotEndAtUtc(), ZoneOffset.UTC);

        final List<OccupiedSlotRow> rows;
        try {
            rows = occupancySlotMapper.findOccupiedSlotsByCourtsAndUtcRange(courtIds, startUtc, endUtc);
        } catch (DataAccessException exception) {
            log.error("批量查询场地时间片占用失败，courtCount={}，错误类型={}",
                    courtIds.size(), exception.getClass().getSimpleName());
            throw new BookingServiceUnavailableException("预约占用查询服务暂不可用，请稍后重试");
        }

        Map<Long, Set<Instant>> map = new HashMap<>();
        for (OccupiedSlotRow row : rows) {
            if (row.courtId() == null || row.slotStartAtUtc() == null) {
                continue;
            }
            map.computeIfAbsent(row.courtId(), key -> new HashSet<>())
                    .add(row.slotStartAtUtc().toInstant(ZoneOffset.UTC));
        }
        return map;
    }

    /**
     * 按方案 2 优先级裁决最终生效单价：
     * 场地专属特殊日期 > 场地专属常规星期 > 项目默认特殊日期 > 项目默认常规星期。
     */
    private BigDecimal resolveEffectivePrice(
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

    private List<NormalizedPriceRule> normalizePriceRules(List<VenuePriceRulePayload> rawRules) {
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

    private List<RawHourlySlot> sliceHourlySlots(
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

    private ZoneId resolveZoneId(Long venueId, String rawZoneId) {
        try {
            return ZoneId.of(rawZoneId);
        } catch (DateTimeException | NullPointerException exception) {
            log.error("场馆时区配置无效，venueId={}，zoneId={}", venueId, rawZoneId);
            throw new BookingServiceUnavailableException("场馆时区配置异常");
        }
    }

    private String normalizeAndValidateSportType(String rawSportType, List<String> enabledSportTypes) {
        if (rawSportType == null || rawSportType.isBlank()) {
            return null;
        }
        String trimmed = rawSportType.trim();
        if (enabledSportTypes == null || !enabledSportTypes.contains(trimmed)) {
            throw new InvalidAvailabilityRequestException("当前场馆未开通该运动类型: " + trimmed);
        }
        return trimmed;
    }

    private List<VenueRuleCourtPayload> filterCourts(
            List<VenueRuleCourtPayload> courts,
            String sportType
    ) {
        if (courts == null || courts.isEmpty()) {
            return List.of();
        }
        if (sportType == null) {
            return courts;
        }
        return courts.stream()
                .filter(court -> sportType.equals(court.sportType()))
                .toList();
    }

    private LocalTime parseHourMinute(String value, String fieldLabel) {
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException | NullPointerException exception) {
            throw new BookingServiceUnavailableException(fieldLabel + "格式异常");
        }
    }

    private Long parseLongSafely(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException exception) {
            throw new BookingServiceUnavailableException("场馆或场地标识格式异常");
        }
    }

    private record RawHourlySlot(
            String startTimeText,
            String endTimeText,
            LocalTime startLocalTime,
            LocalTime endLocalTime,
            Instant slotStartAtUtc,
            Instant slotEndAtUtc
    ) {
    }

    private record NormalizedPriceRule(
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
