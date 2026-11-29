package com.sportsvenue.venue.discovery.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.court.dto.CourtSummary;
import com.sportsvenue.venue.court.service.CourtService;
import com.sportsvenue.venue.discovery.dto.PublicVenueDetail;
import com.sportsvenue.venue.merchant.constant.MerchantStatus;
import com.sportsvenue.venue.merchant.entity.MerchantEntity;
import com.sportsvenue.venue.merchant.mapper.MerchantMapper;
import com.sportsvenue.venue.pricing.dto.PriceRuleItem;
import com.sportsvenue.venue.pricing.service.PriceRuleService;
import com.sportsvenue.venue.schedule.dto.ScheduleRuleItem;
import com.sportsvenue.venue.schedule.dto.SpecialDateRuleItem;
import com.sportsvenue.venue.schedule.service.ScheduleService;
import com.sportsvenue.venue.venue.constant.SportType;
import com.sportsvenue.venue.venue.constant.VenueReviewStatus;
import com.sportsvenue.venue.venue.constant.VenueStatus;
import com.sportsvenue.venue.venue.dto.VenueSummary;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import com.sportsvenue.venue.venue.exception.InvalidVenueRequestException;
import com.sportsvenue.venue.venue.exception.VenueNotFoundException;
import com.sportsvenue.venue.venue.exception.VenueServiceUnavailableException;
import com.sportsvenue.venue.venue.mapper.VenueMapper;
import com.sportsvenue.venue.venue.service.VenueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 已登录用户的场馆发现与详情聚合查询服务。
 */
@Service
public class PublicVenueService {

    private static final Logger log = LoggerFactory.getLogger(PublicVenueService.class);
    private static final String HIDDEN_VENUE_MESSAGE = "场馆不存在或暂未上架";

    private final VenueMapper venueMapper;
    private final MerchantMapper merchantMapper;
    private final VenueService venueService;
    private final CourtService courtService;
    private final ScheduleService scheduleService;
    private final PriceRuleService priceRuleService;
    private final Clock clock;

    public PublicVenueService(
            VenueMapper venueMapper,
            MerchantMapper merchantMapper,
            VenueService venueService,
            CourtService courtService,
            ScheduleService scheduleService,
            PriceRuleService priceRuleService,
            Clock applicationClock
    ) {
        this.venueMapper = venueMapper;
        this.merchantMapper = merchantMapper;
        this.venueService = venueService;
        this.courtService = courtService;
        this.scheduleService = scheduleService;
        this.priceRuleService = priceRuleService;
        this.clock = applicationClock;
    }

    /**
     * 分页查询已审核、已上架且所属商家处于 ACTIVE 状态的场馆列表。
     */
    public PageResult<VenueSummary> listPublicVenues(
            int page,
            int pageSize,
            String sportType,
            String city,
            String district,
            String keyword
    ) {
        String normalizedSportType = normalizeSportTypeFilter(sportType);
        String cityPattern = toContainsLikePattern(city);
        String districtPattern = toContainsLikePattern(district);
        String keywordPattern = toContainsLikePattern(keyword);

        try {
            Page<VenueEntity> mpPage = new Page<>(page, pageSize);
            Page<VenueEntity> result = venueMapper.selectPublicVenuesPage(
                    mpPage,
                    normalizedSportType,
                    cityPattern,
                    districtPattern,
                    keywordPattern
            );
            return venueService.buildVenueSummaryPage(result);
        } catch (DataAccessException exception) {
            log.error("查询场馆发现列表失败，错误类型={}", exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 查询单个可见场馆详情，聚合启用中场地、营业排期与有效价格规则。
     */
    public PublicVenueDetail getPublicVenueDetail(Long venueId) {
        final VenueEntity venue;
        try {
            venue = venueMapper.selectById(venueId);
            if (!isPubliclyVisibleVenue(venue)) {
                throw new VenueNotFoundException(HIDDEN_VENUE_MESSAGE);
            }
            MerchantEntity merchant = merchantMapper.selectById(venue.getMerchantId());
            if (merchant == null || !MerchantStatus.ACTIVE.equals(merchant.getMerchantStatus())) {
                throw new VenueNotFoundException(HIDDEN_VENUE_MESSAGE);
            }
        } catch (DataAccessException exception) {
            log.error("查询场馆发现详情失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }

        LocalDate venueToday = LocalDate.now(clock.withZone(ZoneId.of(venue.getZoneId())));

        final VenueSummary venueSummary;
        try {
            venueSummary = venueService.toVenueSummary(venue);
        } catch (DataAccessException exception) {
            log.error("组装场馆摘要失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }

        List<CourtSummary> activeCourts = courtService.listActiveCourtsForDiscovery(venueId);
        Set<Long> activeCourtIds = activeCourts.stream()
                .map(court -> Long.parseLong(court.courtId()))
                .collect(Collectors.toSet());
        List<ScheduleRuleItem> schedules = scheduleService.listSchedulesForDiscovery(venueId);
        List<SpecialDateRuleItem> specialDates =
                scheduleService.listUpcomingSpecialDatesForDiscovery(venueId, venueToday);
        List<PriceRuleItem> priceRules =
                priceRuleService.listPriceRulesForDiscovery(venueId, venueToday, activeCourtIds);

        return new PublicVenueDetail(venueSummary, activeCourts, schedules, specialDates, priceRules);
    }

    /**
     * 将用户输入转换为 ESCAPE '!' 安全的 SQL LIKE 包含匹配模式；空白输入返回 null。
     */
    public static String toContainsLikePattern(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String escaped = raw.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escaped + "%";
    }

    private String normalizeSportTypeFilter(String sportType) {
        if (sportType == null || sportType.isBlank()) {
            return null;
        }
        String trimmed = sportType.trim();
        if (!SportType.ALL.contains(trimmed)) {
            throw new InvalidVenueRequestException("无效的运动类型筛选参数: " + trimmed);
        }
        return trimmed;
    }

    private boolean isPubliclyVisibleVenue(VenueEntity venue) {
        if (venue == null || !VenueReviewStatus.APPROVED.equals(venue.getReviewStatus())) {
            return false;
        }
        return VenueStatus.OPEN.equals(venue.getVenueStatus())
                || VenueStatus.PAUSED.equals(venue.getVenueStatus());
    }
}
