package com.sportsvenue.venue.pricing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.venue.court.entity.CourtEntity;
import com.sportsvenue.venue.court.service.CourtService;
import com.sportsvenue.venue.pricing.constant.CalendarScope;
import com.sportsvenue.venue.pricing.constant.PriceScope;
import com.sportsvenue.venue.pricing.dto.PriceRuleItem;
import com.sportsvenue.venue.pricing.dto.PriceRuleUpsertRequest;
import com.sportsvenue.venue.pricing.entity.PriceRuleEntity;
import com.sportsvenue.venue.pricing.exception.InvalidPriceRuleRequestException;
import com.sportsvenue.venue.pricing.exception.PriceRuleNotFoundException;
import com.sportsvenue.venue.pricing.exception.PriceRuleServiceUnavailableException;
import com.sportsvenue.venue.pricing.exception.PriceRuleStateConflictException;
import com.sportsvenue.venue.pricing.mapper.PriceRuleMapper;
import com.sportsvenue.venue.pricing.support.PriceIntervalMerger;
import com.sportsvenue.venue.pricing.support.PriceIntervalMerger.TimePriceSegment;
import com.sportsvenue.venue.shared.support.VenueCacheSupport;
import com.sportsvenue.venue.venue.constant.SportType;
import com.sportsvenue.venue.venue.constant.VenueStatus;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import com.sportsvenue.venue.venue.service.VenueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 场馆分时价格规则管理服务：支持运动项目默认价与场地专属价，以及同维度重叠自动拆分与相邻同价合并。
 */
@Service
public class PriceRuleService {

    private static final Logger log = LoggerFactory.getLogger(PriceRuleService.class);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");

    private static final Comparator<PriceRuleEntity> DISPLAY_COMPARATOR = Comparator
            .comparing((PriceRuleEntity r) -> PriceScope.SPORT_TYPE.equals(r.getPriceScope()) ? 0 : 1)
            .thenComparing(r -> {
                if (r.getSportType() != null) {
                    int idx = SportType.ORDERED_ALL.indexOf(r.getSportType());
                    return idx >= 0 ? idx : Integer.MAX_VALUE;
                }
                return Integer.MAX_VALUE;
            })
            .thenComparing(r -> r.getCourtId() == null ? 0L : r.getCourtId())
            .thenComparing(r -> CalendarScope.WEEKLY.equals(r.getCalendarScope()) ? 0 : 1)
            .thenComparing(r -> r.getWeekday() == null ? 0 : r.getWeekday())
            .thenComparing(r -> r.getBusinessDate() == null ? LocalDate.MIN : r.getBusinessDate())
            .thenComparing(PriceRuleEntity::getStartTime);

    private final PriceRuleMapper priceRuleMapper;
    private final VenueService venueService;
    private final CourtService courtService;
    private final VenueCacheSupport venueCacheSupport;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public PriceRuleService(
            PriceRuleMapper priceRuleMapper,
            VenueService venueService,
            CourtService courtService,
            VenueCacheSupport venueCacheSupport,
            Clock applicationClock,
            PlatformTransactionManager transactionManager
    ) {
        this.priceRuleMapper = priceRuleMapper;
        this.venueService = venueService;
        this.courtService = courtService;
        this.venueCacheSupport = venueCacheSupport;
        this.clock = applicationClock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 查询场馆全部价格规则（所属商家与平台管理员均可只读查看，支持可选范围/日期维度筛选）。
     */
    public List<PriceRuleItem> listVenuePriceRules(
            AuthenticatedUser currentUser,
            Long venueId,
            String priceScope,
            String calendarScope
    ) {
        String normalizedPriceScope = normalizeOptionalEnum(priceScope, PriceScope.ALL, "无效的价格范围筛选参数");
        String normalizedCalendarScope = normalizeOptionalEnum(calendarScope, CalendarScope.ALL, "无效的日期维度筛选参数");
        venueService.requireVenueReadableByMerchantOrAdmin(currentUser, venueId);

        try {
            return priceRuleMapper.selectList(
                            Wrappers.lambdaQuery(PriceRuleEntity.class)
                                    .eq(PriceRuleEntity::getVenueId, venueId)
                                    .eq(normalizedPriceScope != null, PriceRuleEntity::getPriceScope, normalizedPriceScope)
                                    .eq(normalizedCalendarScope != null, PriceRuleEntity::getCalendarScope, normalizedCalendarScope)
                    )
                    .stream()
                    .sorted(DISPLAY_COMPARATOR)
                    .map(PriceRuleItem::from)
                    .toList();
        } catch (DataAccessException exception) {
            log.error("查询价格规则列表失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new PriceRuleServiceUnavailableException("价格规则服务暂不可用");
        }
    }

    /**
     * 查询场馆在场馆发现详情页可见的有效价格规则（内部只读复用）。
     */
    public List<PriceRuleItem> listPriceRulesForDiscovery(
            Long venueId,
            LocalDate fromDate,
            Set<Long> activeCourtIds
    ) {
        try {
            List<PriceRuleEntity> entities = priceRuleMapper.selectList(
                    Wrappers.lambdaQuery(PriceRuleEntity.class)
                            .eq(PriceRuleEntity::getVenueId, venueId)
                            .and(wrapper -> wrapper
                                    .eq(PriceRuleEntity::getCalendarScope, CalendarScope.WEEKLY)
                                    .or(special -> special
                                            .eq(PriceRuleEntity::getCalendarScope, CalendarScope.SPECIAL_DATE)
                                            .ge(PriceRuleEntity::getBusinessDate, fromDate)))
            );
            return filterAndSortForDiscovery(entities, fromDate, activeCourtIds);
        } catch (DataAccessException exception) {
            log.error("查询公开价格规则失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new PriceRuleServiceUnavailableException("价格规则服务暂不可用");
        }
    }

    /**
     * 查询指定营业日可能命中的有效价格规则（当日星期常规价 + 当日特殊日期价，过滤已停用场地专属价）。
     */
    public List<PriceRuleItem> listPriceRulesForBookingDate(
            Long venueId,
            LocalDate businessDate,
            Set<Long> activeCourtIds
    ) {
        try {
            int weekday = businessDate.getDayOfWeek().getValue();
            Set<Long> validCourtIds = activeCourtIds == null ? Set.of() : activeCourtIds;
            return priceRuleMapper.selectList(
                            Wrappers.lambdaQuery(PriceRuleEntity.class)
                                    .eq(PriceRuleEntity::getVenueId, venueId)
                                    .and(wrapper -> wrapper
                                            .nested(weekly -> weekly
                                                    .eq(PriceRuleEntity::getCalendarScope, CalendarScope.WEEKLY)
                                                    .eq(PriceRuleEntity::getWeekday, weekday))
                                            .or(special -> special
                                                    .eq(PriceRuleEntity::getCalendarScope, CalendarScope.SPECIAL_DATE)
                                                    .eq(PriceRuleEntity::getBusinessDate, businessDate)))
                    )
                    .stream()
                    .filter(rule -> {
                        if (PriceScope.COURT.equals(rule.getPriceScope())) {
                            return rule.getCourtId() != null && validCourtIds.contains(rule.getCourtId());
                        }
                        return true;
                    })
                    .sorted(DISPLAY_COMPARATOR)
                    .map(PriceRuleItem::from)
                    .toList();
        } catch (DataAccessException exception) {
            log.error("查询指定营业日价格规则失败，venueId={}，businessDate={}，错误类型={}",
                    venueId, businessDate, exception.getClass().getSimpleName());
            throw new PriceRuleServiceUnavailableException("价格规则服务暂不可用");
        }
    }

    /**
     * 过滤过期特殊日期价格与已停用场地专属价格，并按统一显示顺序排列。
     */
    public static List<PriceRuleItem> filterAndSortForDiscovery(
            List<PriceRuleEntity> entities,
            LocalDate fromDate,
            Set<Long> activeCourtIds
    ) {
        Set<Long> validCourtIds = activeCourtIds == null ? Set.of() : activeCourtIds;
        return entities.stream()
                .filter(rule -> {
                    if (CalendarScope.SPECIAL_DATE.equals(rule.getCalendarScope())) {
                        if (rule.getBusinessDate() == null || rule.getBusinessDate().isBefore(fromDate)) {
                            return false;
                        }
                    }
                    if (PriceScope.COURT.equals(rule.getPriceScope())) {
                        return rule.getCourtId() != null && validCourtIds.contains(rule.getCourtId());
                    }
                    return true;
                })
                .sorted(DISPLAY_COMPARATOR)
                .map(PriceRuleItem::from)
                .toList();
    }

    /**
     * 新增价格规则：同维度下存在重叠时段时自动拆分覆盖旧区间并合并相邻同价区间。
     * 先在事务外向 user-service 解析商家归属，再开启短事务写入。
     */
    public PriceRuleItem createPriceRule(
            AuthenticatedUser currentUser,
            Long venueId,
            PriceRuleUpsertRequest request
    ) {
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);
        return transactionTemplate.execute(status -> {
            VenueEntity venue = requireWritableVenue(merchantId, venueId, true);
            ValidatedRuleInput input = validateAndNormalizeInput(venue, request);

            try {
                PriceRuleItem saved = applyDimensionMergeAndSave(venueId, input);
                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return saved;
            } catch (DataAccessException exception) {
                log.error("新增价格规则失败，venueId={}，错误类型={}",
                        venueId, exception.getClass().getSimpleName());
                throw new PriceRuleServiceUnavailableException("价格规则服务暂不可用");
            }
        });
    }

    /**
     * 修改价格规则：支持修改适用范围、日期维度、时段或单价，自动处理目标维度区间拆分合并。
     */
    public PriceRuleItem updatePriceRule(
            AuthenticatedUser currentUser,
            Long venueId,
            Long priceRuleId,
            PriceRuleUpsertRequest request
    ) {
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);
        return transactionTemplate.execute(status -> {
            VenueEntity venue = requireWritableVenue(merchantId, venueId, true);
            ValidatedRuleInput input = validateAndNormalizeInput(venue, request);

            try {
                PriceRuleEntity existing = loadRequiredRuleInVenue(venueId, priceRuleId);
                if (priceRuleMapper.delete(
                        Wrappers.lambdaQuery(PriceRuleEntity.class)
                                .eq(PriceRuleEntity::getPriceRuleId, existing.getPriceRuleId())
                                .eq(PriceRuleEntity::getVenueId, venueId)
                ) != 1) {
                    throw new PriceRuleStateConflictException("价格规则已被其他操作修改，请刷新后重试");
                }
                PriceRuleItem saved = applyDimensionMergeAndSave(venueId, input);
                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return saved;
            } catch (DataAccessException exception) {
                log.error("更新价格规则失败，venueId={}，priceRuleId={}，错误类型={}",
                        venueId, priceRuleId, exception.getClass().getSimpleName());
                throw new PriceRuleServiceUnavailableException("价格规则服务暂不可用");
            }
        });
    }

    /**
     * 删除指定价格规则（物理删除，不影响历史订单价格快照）。
     */
    public void deletePriceRule(
            AuthenticatedUser currentUser,
            Long venueId,
            Long priceRuleId
    ) {
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);
        transactionTemplate.executeWithoutResult(status -> {
            requireWritableVenue(merchantId, venueId, false);
            try {
                int deleted = priceRuleMapper.delete(
                        Wrappers.lambdaQuery(PriceRuleEntity.class)
                                .eq(PriceRuleEntity::getVenueId, venueId)
                                .eq(PriceRuleEntity::getPriceRuleId, priceRuleId)
                );
                if (deleted == 0) {
                    throw new PriceRuleNotFoundException("价格规则不存在");
                }
                venueCacheSupport.evictVenueAfterCommit(venueId, false);
            } catch (DataAccessException exception) {
                log.error("删除价格规则失败，venueId={}，priceRuleId={}，错误类型={}",
                        venueId, priceRuleId, exception.getClass().getSimpleName());
                throw new PriceRuleServiceUnavailableException("价格规则服务暂不可用");
            }
        });
    }

    private PriceRuleItem applyDimensionMergeAndSave(Long venueId, ValidatedRuleInput input) {
        LambdaQueryWrapper<PriceRuleEntity> dimensionQuery = buildDimensionQuery(venueId, input);
        List<PriceRuleEntity> existingInDimension = priceRuleMapper.selectList(dimensionQuery);

        List<TimePriceSegment> existingSegments = existingInDimension.stream()
                .map(r -> new TimePriceSegment(
                        r.getStartTime(),
                        r.getEndTime(),
                        r.getAmount().setScale(2, RoundingMode.UNNECESSARY)
                ))
                .toList();
        TimePriceSegment incomingSegment = new TimePriceSegment(input.startTime(), input.endTime(), input.amount());
        List<TimePriceSegment> mergedSegments = PriceIntervalMerger.mergeWithOverride(existingSegments, incomingSegment);

        if (!existingInDimension.isEmpty()) {
            priceRuleMapper.delete(dimensionQuery);
        }

        PriceRuleEntity matchedRule = null;
        for (TimePriceSegment segment : mergedSegments) {
            PriceRuleEntity entity = new PriceRuleEntity();
            entity.setVenueId(venueId);
            entity.setPriceScope(input.priceScope());
            entity.setSportType(input.sportType());
            entity.setCourtId(input.courtId());
            entity.setCalendarScope(input.calendarScope());
            entity.setWeekday(input.weekday());
            entity.setBusinessDate(input.businessDate());
            entity.setStartTime(segment.startTime());
            entity.setEndTime(segment.endTime());
            entity.setAmount(segment.amount());
            entity.setVersion(0L);
            if (priceRuleMapper.insert(entity) != 1) {
                throw new PriceRuleServiceUnavailableException("保存价格规则失败");
            }
            if (!segment.startTime().isAfter(input.startTime())
                    && !segment.endTime().isBefore(input.endTime())) {
                matchedRule = entity;
            }
        }

        if (matchedRule == null) {
            throw new PriceRuleServiceUnavailableException("保存后未能定位目标价格规则");
        }
        return PriceRuleItem.from(matchedRule);
    }

    private LambdaQueryWrapper<PriceRuleEntity> buildDimensionQuery(Long venueId, ValidatedRuleInput input) {
        LambdaQueryWrapper<PriceRuleEntity> query = Wrappers.lambdaQuery(PriceRuleEntity.class)
                .eq(PriceRuleEntity::getVenueId, venueId)
                .eq(PriceRuleEntity::getPriceScope, input.priceScope())
                .eq(PriceRuleEntity::getCalendarScope, input.calendarScope());
        if (PriceScope.SPORT_TYPE.equals(input.priceScope())) {
            query.eq(PriceRuleEntity::getSportType, input.sportType())
                    .isNull(PriceRuleEntity::getCourtId);
        } else {
            query.eq(PriceRuleEntity::getCourtId, input.courtId())
                    .isNull(PriceRuleEntity::getSportType);
        }
        if (CalendarScope.WEEKLY.equals(input.calendarScope())) {
            query.eq(PriceRuleEntity::getWeekday, input.weekday())
                    .isNull(PriceRuleEntity::getBusinessDate);
        } else {
            query.eq(PriceRuleEntity::getBusinessDate, input.businessDate())
                    .isNull(PriceRuleEntity::getWeekday);
        }
        return query;
    }

    private VenueEntity requireWritableVenue(Long merchantId, Long venueId, boolean lockVenueRow) {
        VenueEntity venue = lockVenueRow
                ? venueService.lockOwnedVenueForMerchantWrite(merchantId, venueId)
                : venueService.requireOwnedVenueForMerchantWrite(merchantId, venueId);
        if (VenueStatus.FORCED_OFFLINE.equals(venue.getVenueStatus())) {
            throw new PriceRuleStateConflictException("场馆已被平台强制下架，暂不允许修改价格规则");
        }
        return venue;
    }

    private PriceRuleEntity loadRequiredRuleInVenue(Long venueId, Long priceRuleId) {
        PriceRuleEntity entity = priceRuleMapper.selectOne(
                Wrappers.lambdaQuery(PriceRuleEntity.class)
                        .eq(PriceRuleEntity::getPriceRuleId, priceRuleId)
                        .eq(PriceRuleEntity::getVenueId, venueId)
        );
        if (entity == null) {
            throw new PriceRuleNotFoundException("价格规则不存在");
        }
        return entity;
    }

    private ValidatedRuleInput validateAndNormalizeInput(VenueEntity venue, PriceRuleUpsertRequest request) {
        String priceScope = request.priceScope().trim();
        if (!PriceScope.ALL.contains(priceScope)) {
            throw new InvalidPriceRuleRequestException("不支持的价格范围: " + priceScope);
        }

        String rawSportType = request.sportType() == null ? "" : request.sportType().trim();
        String rawCourtId = request.courtId() == null ? "" : request.courtId().trim();

        String sportType = null;
        Long courtId = null;
        if (PriceScope.SPORT_TYPE.equals(priceScope)) {
            if (rawSportType.isEmpty()) {
                throw new InvalidPriceRuleRequestException("项目默认价必须指定运动类型");
            }
            if (!rawCourtId.isEmpty()) {
                throw new InvalidPriceRuleRequestException("项目默认价不能指定具体场地");
            }
            if (!SportType.ALL.contains(rawSportType)) {
                throw new InvalidPriceRuleRequestException("不支持的运动类型: " + rawSportType);
            }
            Set<String> venueSportTypes = venueService.getVenueSportTypes(venue.getVenueId());
            if (!venueSportTypes.contains(rawSportType)) {
                throw new InvalidPriceRuleRequestException("当前场馆未开通该运动类型: " + rawSportType);
            }
            sportType = rawSportType;
        } else {
            if (rawCourtId.isEmpty()) {
                throw new InvalidPriceRuleRequestException("场地专属价必须指定具体场地");
            }
            if (!rawSportType.isEmpty()) {
                throw new InvalidPriceRuleRequestException("场地专属价无需传递运动类型");
            }
            try {
                courtId = Long.parseLong(rawCourtId);
            } catch (NumberFormatException exception) {
                throw new InvalidPriceRuleRequestException("场地 ID 格式无效");
            }
            CourtEntity court = courtService.requireCourtInVenue(venue.getVenueId(), courtId);
            if (!Objects.equals(court.getVenueId(), venue.getVenueId())) {
                throw new InvalidPriceRuleRequestException("目标场地不属于当前场馆");
            }
        }

        String calendarScope = request.calendarScope().trim();
        if (!CalendarScope.ALL.contains(calendarScope)) {
            throw new InvalidPriceRuleRequestException("不支持的日期维度: " + calendarScope);
        }

        Integer weekday = null;
        LocalDate businessDate = null;
        if (CalendarScope.WEEKLY.equals(calendarScope)) {
            if (request.weekday() == null) {
                throw new InvalidPriceRuleRequestException("常规星期价格必须指定星期（1~7）");
            }
            if (request.businessDate() != null) {
                throw new InvalidPriceRuleRequestException("常规星期价格不能填写特殊日期");
            }
            weekday = request.weekday();
        } else {
            if (request.businessDate() == null) {
                throw new InvalidPriceRuleRequestException("特殊日期价格必须指定日期");
            }
            if (request.weekday() != null) {
                throw new InvalidPriceRuleRequestException("特殊日期价格不能填写星期");
            }
            LocalDate venueToday = LocalDate.now(clock.withZone(ZoneId.of(venue.getZoneId())));
            if (request.businessDate().isBefore(venueToday)) {
                throw new InvalidPriceRuleRequestException("不能设置早于场馆当地今日（" + venueToday + "）的历史价格规则");
            }
            businessDate = request.businessDate();
        }

        LocalTime startTime = parseHourlyTime(request.startTime().trim(), "开始时间");
        LocalTime endTime = parseHourlyTime(request.endTime().trim(), "结束时间");
        if (!startTime.isBefore(endTime)) {
            throw new InvalidPriceRuleRequestException("开始时间必须早于结束时间（不支持跨午夜）");
        }

        BigDecimal normalizedAmount = normalizeAmount(request.amount());

        return new ValidatedRuleInput(
                priceScope,
                sportType,
                courtId,
                calendarScope,
                weekday,
                businessDate,
                startTime,
                endTime,
                normalizedAmount
        );
    }

    private LocalTime parseHourlyTime(String value, String fieldLabel) {
        final LocalTime time;
        try {
            time = LocalTime.parse(value);
        } catch (DateTimeParseException exception) {
            throw new InvalidPriceRuleRequestException(fieldLabel + "格式无效，请使用 HH:mm 格式");
        }
        if (time.getMinute() != 0 || time.getSecond() != 0 || time.getNano() != 0) {
            throw new InvalidPriceRuleRequestException(fieldLabel + "必须整点对齐（分钟必须为 00）");
        }
        return time;
    }

    private BigDecimal normalizeAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            throw new InvalidPriceRuleRequestException("价格金额不能为空");
        }
        if (rawAmount.compareTo(BigDecimal.ZERO) < 0 || rawAmount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidPriceRuleRequestException("价格金额必须在 0.00 到 99999999.99 之间");
        }
        BigDecimal stripped = rawAmount.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new InvalidPriceRuleRequestException("价格金额最多支持 2 位小数（精确到分）");
        }
        return rawAmount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String normalizeOptionalEnum(String value, Set<String> allowed, String errorPrefix) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (!allowed.contains(trimmed)) {
            throw new InvalidPriceRuleRequestException(errorPrefix + ": " + trimmed);
        }
        return trimmed;
    }

    private record ValidatedRuleInput(
            String priceScope,
            String sportType,
            Long courtId,
            String calendarScope,
            Integer weekday,
            LocalDate businessDate,
            LocalTime startTime,
            LocalTime endTime,
            BigDecimal amount
    ) {
    }
}
