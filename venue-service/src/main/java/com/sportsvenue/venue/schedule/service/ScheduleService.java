package com.sportsvenue.venue.schedule.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.venue.schedule.dto.ScheduleItemInput;
import com.sportsvenue.venue.schedule.dto.ScheduleRuleItem;
import com.sportsvenue.venue.schedule.dto.SpecialDateRuleItem;
import com.sportsvenue.venue.schedule.dto.SpecialDateUpsertRequest;
import com.sportsvenue.venue.schedule.dto.WeeklySchedulePutRequest;
import com.sportsvenue.venue.schedule.entity.BusinessScheduleRuleEntity;
import com.sportsvenue.venue.schedule.entity.SpecialDateRuleEntity;
import com.sportsvenue.venue.schedule.exception.InvalidScheduleRequestException;
import com.sportsvenue.venue.schedule.exception.ScheduleServiceUnavailableException;
import com.sportsvenue.venue.schedule.exception.ScheduleStateConflictException;
import com.sportsvenue.venue.schedule.exception.SpecialDateNotFoundException;
import com.sportsvenue.venue.schedule.mapper.BusinessScheduleRuleMapper;
import com.sportsvenue.venue.schedule.mapper.SpecialDateRuleMapper;
import com.sportsvenue.venue.shared.support.VenueCacheSupport;
import com.sportsvenue.venue.venue.constant.VenueStatus;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import com.sportsvenue.venue.venue.service.VenueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 场馆常规星期营业排期与特殊日期覆盖/闭馆规则服务。
 */
@Service
public class ScheduleService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleService.class);

    private final BusinessScheduleRuleMapper scheduleRuleMapper;
    private final SpecialDateRuleMapper specialDateRuleMapper;
    private final VenueService venueService;
    private final VenueCacheSupport venueCacheSupport;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public ScheduleService(
            BusinessScheduleRuleMapper scheduleRuleMapper,
            SpecialDateRuleMapper specialDateRuleMapper,
            VenueService venueService,
            VenueCacheSupport venueCacheSupport,
            Clock applicationClock,
            PlatformTransactionManager transactionManager
    ) {
        this.scheduleRuleMapper = scheduleRuleMapper;
        this.specialDateRuleMapper = specialDateRuleMapper;
        this.venueService = venueService;
        this.venueCacheSupport = venueCacheSupport;
        this.clock = applicationClock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 查询场馆常规星期营业排期（所属商家或平台管理员均可只读查看）。
     */
    public List<ScheduleRuleItem> listVenueSchedules(AuthenticatedUser currentUser, Long venueId) {
        venueService.requireVenueReadableByMerchantOrAdmin(currentUser, venueId);
        try {
            return loadOrderedSchedules(venueId);
        } catch (DataAccessException exception) {
            log.error("查询常规营业排期失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
        }
    }

    /**
     * 查询场馆常规星期营业排期，供场馆发现详情展示（内部只读复用）。
     */
    public List<ScheduleRuleItem> listSchedulesForDiscovery(Long venueId) {
        try {
            return loadOrderedSchedules(venueId);
        } catch (DataAccessException exception) {
            log.error("查询公开常规营业排期失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
        }
    }

    /**
     * 查询场馆当日及未来特殊日期规则，供场馆发现详情展示（内部只读复用）。
     */
    public List<SpecialDateRuleItem> listUpcomingSpecialDatesForDiscovery(Long venueId, LocalDate fromDate) {
        try {
            return specialDateRuleMapper.selectList(
                            Wrappers.lambdaQuery(SpecialDateRuleEntity.class)
                                    .eq(SpecialDateRuleEntity::getVenueId, venueId)
                                    .ge(SpecialDateRuleEntity::getBusinessDate, fromDate)
                                    .orderByAsc(SpecialDateRuleEntity::getBusinessDate)
                    )
                    .stream()
                    .map(SpecialDateRuleItem::from)
                    .toList();
        } catch (DataAccessException exception) {
            log.error("查询公开特殊日期规则失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
        }
    }

    /**
     * 按营业日精确查询特殊日期规则（内部只读复用）。
     */
    public Optional<SpecialDateRuleItem> findSpecialDateForDiscovery(Long venueId, LocalDate businessDate) {
        try {
            SpecialDateRuleEntity entity = specialDateRuleMapper.selectOne(
                    Wrappers.lambdaQuery(SpecialDateRuleEntity.class)
                            .eq(SpecialDateRuleEntity::getVenueId, venueId)
                            .eq(SpecialDateRuleEntity::getBusinessDate, businessDate)
            );
            return Optional.ofNullable(entity).map(SpecialDateRuleItem::from);
        } catch (DataAccessException exception) {
            log.error("按日期查询特殊营业规则失败，venueId={}，businessDate={}，错误类型={}",
                    venueId, businessDate, exception.getClass().getSimpleName());
            throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
        }
    }

    /**
     * 按 ISO 星期查询常规营业排期（内部只读复用）。
     */
    public Optional<ScheduleRuleItem> findWeeklyScheduleForDiscovery(Long venueId, int weekday) {
        try {
            BusinessScheduleRuleEntity entity = scheduleRuleMapper.selectOne(
                    Wrappers.lambdaQuery(BusinessScheduleRuleEntity.class)
                            .eq(BusinessScheduleRuleEntity::getVenueId, venueId)
                            .eq(BusinessScheduleRuleEntity::getWeekday, weekday)
            );
            return Optional.ofNullable(entity).map(ScheduleRuleItem::from);
        } catch (DataAccessException exception) {
            log.error("按星期查询常规营业排期失败，venueId={}，weekday={}，错误类型={}",
                    venueId, weekday, exception.getClass().getSimpleName());
            throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
        }
    }

    /**
     * 整周覆盖保存场馆常规营业排期（必须一次提交完整周一至周日 7 天配置）。
     * 先在事务外校验入参并解析商家归属，再开启短事务写入。
     */
    public List<ScheduleRuleItem> replaceVenueSchedules(
            AuthenticatedUser currentUser,
            Long venueId,
            WeeklySchedulePutRequest request
    ) {
        Map<Integer, ValidatedScheduleDay> validatedDays = new HashMap<>(7);
        for (ScheduleItemInput item : request.items()) {
            int weekday = item.weekday();
            if (validatedDays.containsKey(weekday)) {
                throw new InvalidScheduleRequestException("星期排期存在重复项: " + weekday);
            }
            ValidatedTimeRange times = validateTimeRange(item.isOpen(), item.openTime(), item.closeTime());
            validatedDays.put(weekday, new ValidatedScheduleDay(weekday, times.isOpen(), times.openTime(), times.closeTime()));
        }
        for (int weekday = 1; weekday <= 7; weekday++) {
            if (!validatedDays.containsKey(weekday)) {
                throw new InvalidScheduleRequestException("缺少星期配置: " + weekday);
            }
        }
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);

        return transactionTemplate.execute(status -> {
            requireWritableVenue(merchantId, venueId, true);
            try {
                List<BusinessScheduleRuleEntity> existingList = scheduleRuleMapper.selectList(
                        Wrappers.lambdaQuery(BusinessScheduleRuleEntity.class)
                                .eq(BusinessScheduleRuleEntity::getVenueId, venueId)
                );
                Map<Integer, BusinessScheduleRuleEntity> existingByWeekday = new HashMap<>(existingList.size());
                for (BusinessScheduleRuleEntity existing : existingList) {
                    existingByWeekday.put(existing.getWeekday(), existing);
                }

                for (int weekday = 1; weekday <= 7; weekday++) {
                    ValidatedScheduleDay day = validatedDays.get(weekday);
                    BusinessScheduleRuleEntity existing = existingByWeekday.get(weekday);
                    if (existing == null) {
                        BusinessScheduleRuleEntity entity = new BusinessScheduleRuleEntity();
                        entity.setVenueId(venueId);
                        entity.setWeekday(day.weekday());
                        entity.setIsOpen(day.isOpen());
                        entity.setOpenTime(day.openTime());
                        entity.setCloseTime(day.closeTime());
                        entity.setVersion(0L);
                        if (scheduleRuleMapper.insert(entity) != 1) {
                            throw new ScheduleServiceUnavailableException("保存常规营业排期失败");
                        }
                    } else {
                        LambdaUpdateWrapper<BusinessScheduleRuleEntity> update = Wrappers
                                .lambdaUpdate(BusinessScheduleRuleEntity.class)
                                .eq(BusinessScheduleRuleEntity::getScheduleId, existing.getScheduleId())
                                .eq(BusinessScheduleRuleEntity::getVersion, existing.getVersion())
                                .set(BusinessScheduleRuleEntity::getIsOpen, day.isOpen())
                                .set(BusinessScheduleRuleEntity::getOpenTime, day.openTime())
                                .set(BusinessScheduleRuleEntity::getCloseTime, day.closeTime())
                                .setSql("version = version + 1");
                        if (scheduleRuleMapper.update(null, update) != 1) {
                            throw new ScheduleStateConflictException("营业排期已被其他操作修改，请刷新后重试");
                        }
                    }
                }

                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return loadOrderedSchedules(venueId);
            } catch (DataAccessException exception) {
                log.error("保存常规营业排期失败，venueId={}，错误类型={}",
                        venueId, exception.getClass().getSimpleName());
                throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
            }
        });
    }

    /**
     * 查询场馆特殊日期规则列表（支持可选日期范围筛选）。
     */
    public List<SpecialDateRuleItem> listVenueSpecialDates(
            AuthenticatedUser currentUser,
            Long venueId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new InvalidScheduleRequestException("开始日期不能晚于结束日期");
        }
        venueService.requireVenueReadableByMerchantOrAdmin(currentUser, venueId);
        try {
            return specialDateRuleMapper.selectList(
                            Wrappers.lambdaQuery(SpecialDateRuleEntity.class)
                                    .eq(SpecialDateRuleEntity::getVenueId, venueId)
                                    .ge(fromDate != null, SpecialDateRuleEntity::getBusinessDate, fromDate)
                                    .le(toDate != null, SpecialDateRuleEntity::getBusinessDate, toDate)
                                    .orderByAsc(SpecialDateRuleEntity::getBusinessDate)
                    )
                    .stream()
                    .map(SpecialDateRuleItem::from)
                    .toList();
        } catch (DataAccessException exception) {
            log.error("查询特殊日期规则失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
        }
    }

    /**
     * 新增或覆盖指定日期的特殊营业/闭馆规则（禁止设置早于场馆当地今日的历史日期）。
     */
    public SpecialDateRuleItem upsertSpecialDateRule(
            AuthenticatedUser currentUser,
            Long venueId,
            LocalDate businessDate,
            SpecialDateUpsertRequest request
    ) {
        ValidatedTimeRange times = validateTimeRange(request.isOpen(), request.openTime(), request.closeTime());
        String remark = request.remark() == null ? "" : request.remark().trim();
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);

        return transactionTemplate.execute(status -> {
            VenueEntity venue = requireWritableVenue(merchantId, venueId, true);
            LocalDate venueToday = LocalDate.now(clock.withZone(ZoneId.of(venue.getZoneId())));
            if (businessDate.isBefore(venueToday)) {
                throw new InvalidScheduleRequestException("不能设置早于场馆当地今日（" + venueToday + "）的历史日期规则");
            }

            try {
                SpecialDateRuleEntity existing = specialDateRuleMapper.selectOne(
                        Wrappers.lambdaQuery(SpecialDateRuleEntity.class)
                                .eq(SpecialDateRuleEntity::getVenueId, venueId)
                                .eq(SpecialDateRuleEntity::getBusinessDate, businessDate)
                );

                if (existing == null) {
                    SpecialDateRuleEntity entity = new SpecialDateRuleEntity();
                    entity.setVenueId(venueId);
                    entity.setBusinessDate(businessDate);
                    entity.setIsOpen(times.isOpen());
                    entity.setOpenTime(times.openTime());
                    entity.setCloseTime(times.closeTime());
                    entity.setRemark(remark);
                    entity.setVersion(0L);
                    if (specialDateRuleMapper.insert(entity) != 1) {
                        throw new ScheduleServiceUnavailableException("保存特殊日期规则失败");
                    }
                } else {
                    LambdaUpdateWrapper<SpecialDateRuleEntity> update = Wrappers
                            .lambdaUpdate(SpecialDateRuleEntity.class)
                            .eq(SpecialDateRuleEntity::getSpecialRuleId, existing.getSpecialRuleId())
                            .eq(SpecialDateRuleEntity::getVersion, existing.getVersion())
                            .set(SpecialDateRuleEntity::getIsOpen, times.isOpen())
                            .set(SpecialDateRuleEntity::getOpenTime, times.openTime())
                            .set(SpecialDateRuleEntity::getCloseTime, times.closeTime())
                            .set(SpecialDateRuleEntity::getRemark, remark)
                            .setSql("version = version + 1");
                    if (specialDateRuleMapper.update(null, update) != 1) {
                        throw new ScheduleStateConflictException("特殊日期规则已被其他操作修改，请刷新后重试");
                    }
                }

                SpecialDateRuleEntity saved = specialDateRuleMapper.selectOne(
                        Wrappers.lambdaQuery(SpecialDateRuleEntity.class)
                                .eq(SpecialDateRuleEntity::getVenueId, venueId)
                                .eq(SpecialDateRuleEntity::getBusinessDate, businessDate)
                );
                if (saved == null) {
                    throw new ScheduleServiceUnavailableException("读取特殊日期规则失败");
                }
                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return SpecialDateRuleItem.from(saved);
            } catch (DataAccessException exception) {
                log.error("保存特殊日期规则失败，venueId={}，businessDate={}，错误类型={}",
                        venueId, businessDate, exception.getClass().getSimpleName());
                throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
            }
        });
    }

    /**
     * 删除指定特殊日期规则，恢复按常规星期排期生效。
     */
    public void deleteSpecialDateRule(
            AuthenticatedUser currentUser,
            Long venueId,
            LocalDate businessDate
    ) {
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);
        transactionTemplate.executeWithoutResult(status -> {
            requireWritableVenue(merchantId, venueId, false);
            try {
                int deleted = specialDateRuleMapper.delete(
                        Wrappers.lambdaQuery(SpecialDateRuleEntity.class)
                                .eq(SpecialDateRuleEntity::getVenueId, venueId)
                                .eq(SpecialDateRuleEntity::getBusinessDate, businessDate)
                );
                if (deleted == 0) {
                    throw new SpecialDateNotFoundException("该日期未配置特殊营业规则");
                }
                venueCacheSupport.evictVenueAfterCommit(venueId, false);
            } catch (DataAccessException exception) {
                log.error("删除特殊日期规则失败，venueId={}，businessDate={}，错误类型={}",
                        venueId, businessDate, exception.getClass().getSimpleName());
                throw new ScheduleServiceUnavailableException("营业排期服务暂不可用");
            }
        });
    }

    private VenueEntity requireWritableVenue(Long merchantId, Long venueId, boolean lockVenueRow) {
        VenueEntity venue = lockVenueRow
                ? venueService.lockOwnedVenueForMerchantWrite(merchantId, venueId)
                : venueService.requireOwnedVenueForMerchantWrite(merchantId, venueId);
        if (VenueStatus.FORCED_OFFLINE.equals(venue.getVenueStatus())) {
            throw new ScheduleStateConflictException("场馆已被平台强制下架，暂不允许修改营业排期");
        }
        return venue;
    }

    private List<ScheduleRuleItem> loadOrderedSchedules(Long venueId) {
        return scheduleRuleMapper.selectList(
                        Wrappers.lambdaQuery(BusinessScheduleRuleEntity.class)
                                .eq(BusinessScheduleRuleEntity::getVenueId, venueId)
                                .orderByAsc(BusinessScheduleRuleEntity::getWeekday)
                )
                .stream()
                .map(ScheduleRuleItem::from)
                .toList();
    }

    private ValidatedTimeRange validateTimeRange(Boolean isOpen, String rawOpenTime, String rawCloseTime) {
        boolean open = Boolean.TRUE.equals(isOpen);
        String trimmedOpen = rawOpenTime == null ? "" : rawOpenTime.trim();
        String trimmedClose = rawCloseTime == null ? "" : rawCloseTime.trim();

        if (!open) {
            if (!trimmedOpen.isEmpty() || !trimmedClose.isEmpty()) {
                throw new InvalidScheduleRequestException("休息或闭馆日期不能配置营业时间");
            }
            return new ValidatedTimeRange(0, null, null);
        }

        if (trimmedOpen.isEmpty() || trimmedClose.isEmpty()) {
            throw new InvalidScheduleRequestException("营业日期必须填写开始时间与结束时间");
        }

        LocalTime openTime = parseHourlyTime(trimmedOpen, "营业开始时间");
        LocalTime closeTime = parseHourlyTime(trimmedClose, "营业结束时间");
        if (!openTime.isBefore(closeTime)) {
            throw new InvalidScheduleRequestException("营业开始时间必须早于结束时间（不支持跨午夜）");
        }
        return new ValidatedTimeRange(1, openTime, closeTime);
    }

    private LocalTime parseHourlyTime(String value, String fieldLabel) {
        final LocalTime time;
        try {
            time = LocalTime.parse(value);
        } catch (DateTimeParseException exception) {
            throw new InvalidScheduleRequestException(fieldLabel + "格式无效，请使用 HH:mm 格式");
        }
        if (time.getMinute() != 0 || time.getSecond() != 0 || time.getNano() != 0) {
            throw new InvalidScheduleRequestException(fieldLabel + "必须整点对齐（分钟必须为 00）");
        }
        return time;
    }

    private record ValidatedTimeRange(int isOpen, LocalTime openTime, LocalTime closeTime) {
    }

    private record ValidatedScheduleDay(int weekday, int isOpen, LocalTime openTime, LocalTime closeTime) {
    }
}
