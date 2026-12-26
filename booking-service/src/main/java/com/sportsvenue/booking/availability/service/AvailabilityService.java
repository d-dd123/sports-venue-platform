package com.sportsvenue.booking.availability.service;

import com.sportsvenue.booking.availability.constant.SlotAvailabilityStatus;
import com.sportsvenue.booking.availability.constant.SlotUnavailableReason;
import com.sportsvenue.booking.availability.dto.AvailabilitySlotItem;
import com.sportsvenue.booking.availability.dto.CourtAvailabilityItem;
import com.sportsvenue.booking.availability.dto.VenueAvailabilityResponse;
import com.sportsvenue.booking.availability.exception.InvalidAvailabilityRequestException;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotRow;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import com.sportsvenue.booking.shared.exception.BookingServiceUnavailableException;
import com.sportsvenue.booking.shared.support.VenueRulesClient;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenueBookingRulesPayload;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenueRuleCourtPayload;
import com.sportsvenue.booking.shared.support.VenueSlotPricingSupport;
import com.sportsvenue.booking.shared.support.VenueSlotPricingSupport.NormalizedPriceRule;
import com.sportsvenue.booking.shared.support.VenueSlotPricingSupport.RawHourlySlot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 场馆实时可预约时间片查询服务：结合 venue-service 规则与 occupancy_slot 批量占用事实计算最终报价与状态。
 */
@Service
public class AvailabilityService {

    private static final Logger log = LoggerFactory.getLogger(AvailabilityService.class);
    private static final String VENUE_STATUS_PAUSED = "PAUSED";
    private static final int MAX_ADVANCE_DAYS = 29;

    private final VenueRulesClient venueRulesClient;
    private final OccupancySlotMapper occupancySlotMapper;
    private final VenueSlotPricingSupport slotPricingSupport;
    private final Clock clock;

    public AvailabilityService(
            VenueRulesClient venueRulesClient,
            OccupancySlotMapper occupancySlotMapper,
            VenueSlotPricingSupport slotPricingSupport,
            Clock applicationClock
    ) {
        this.venueRulesClient = venueRulesClient;
        this.occupancySlotMapper = occupancySlotMapper;
        this.slotPricingSupport = slotPricingSupport;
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
        // 不依赖场馆时区的粗粒度边界前置拦截（UTC ±1 天绝对覆盖全球所有 IANA 时区），
        // 阻止明显越界日期穿透 venue-service 或灌入垃圾日期缓存。
        LocalDate utcToday = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (businessDate.isBefore(utcToday.minusDays(1))
                || businessDate.isAfter(utcToday.plusDays(MAX_ADVANCE_DAYS + 1))) {
            throw new InvalidAvailabilityRequestException(
                    "查询日期超出允许范围（仅支持查询未来 " + MAX_ADVANCE_DAYS + " 天内的可预约时间片）"
            );
        }

        VenueBookingRulesPayload rules = venueRulesClient.getVenueBookingRules(venueId, businessDate);

        ZoneId venueZone = slotPricingSupport.resolveZoneId(venueId, rules.zoneId());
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

        LocalTime openTime = slotPricingSupport.parseHourMinute(rules.openTime(), "营业开始时间");
        LocalTime closeTime = slotPricingSupport.parseHourMinute(rules.closeTime(), "营业结束时间");
        List<RawHourlySlot> rawSlots = slotPricingSupport.sliceHourlySlots(businessDate, venueZone, openTime, closeTime);

        Map<Long, Set<Instant>> occupiedByCourt = loadOccupiedSlotsMap(candidateCourts, rawSlots);
        List<NormalizedPriceRule> priceRules = slotPricingSupport.normalizePriceRules(rules.priceRules());
        int targetWeekday = businessDate.getDayOfWeek().getValue();
        boolean venuePaused = VENUE_STATUS_PAUSED.equals(rules.venueStatus());

        List<CourtAvailabilityItem> courtItems = new ArrayList<>(candidateCourts.size());
        for (VenueRuleCourtPayload court : candidateCourts) {
            Long courtIdLong = parseLongSafely(court.courtId());
            Set<Instant> courtOccupiedSlots = occupiedByCourt.getOrDefault(courtIdLong, Set.of());

            List<AvailabilitySlotItem> slots = new ArrayList<>(rawSlots.size());
            for (RawHourlySlot rawSlot : rawSlots) {
                BigDecimal unitAmount = slotPricingSupport.resolveEffectivePrice(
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
                slotPricingSupport.formatHourMinute(openTime),
                slotPricingSupport.formatHourMinute(closeTime),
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

    private Long parseLongSafely(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException exception) {
            throw new BookingServiceUnavailableException("场馆或场地标识格式异常");
        }
    }
}
