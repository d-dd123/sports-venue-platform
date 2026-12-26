package com.sportsvenue.venue.court.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.venue.court.constant.CourtStatus;
import com.sportsvenue.venue.court.dto.CourtCreateRequest;
import com.sportsvenue.venue.court.dto.CourtStatusUpdateRequest;
import com.sportsvenue.venue.court.dto.CourtSummary;
import com.sportsvenue.venue.court.dto.CourtUpdateRequest;
import com.sportsvenue.venue.court.entity.CourtEntity;
import com.sportsvenue.venue.court.exception.CourtNotFoundException;
import com.sportsvenue.venue.court.exception.CourtServiceUnavailableException;
import com.sportsvenue.venue.court.exception.CourtStateConflictException;
import com.sportsvenue.venue.court.exception.InvalidCourtRequestException;
import com.sportsvenue.venue.court.mapper.CourtMapper;
import com.sportsvenue.venue.shared.support.VenueCacheSupport;
import com.sportsvenue.venue.venue.constant.SportType;
import com.sportsvenue.venue.venue.constant.VenueStatus;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import com.sportsvenue.venue.venue.service.VenueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 场馆内运动场地管理服务：查询、自动递增编号新增、编辑与启停。
 */
@Service
public class CourtService {

    private static final Logger log = LoggerFactory.getLogger(CourtService.class);
    private static final Pattern NUMERIC_CODE_PATTERN = Pattern.compile("^\\d+$");

    private static final Comparator<CourtEntity> COURT_DISPLAY_COMPARATOR = Comparator
            .comparingInt((CourtEntity c) -> {
                int idx = SportType.ORDERED_ALL.indexOf(c.getSportType());
                return idx >= 0 ? idx : Integer.MAX_VALUE;
            })
            .thenComparing((a, b) -> compareCourtCode(a.getCourtCode(), b.getCourtCode()));

    private final CourtMapper courtMapper;
    private final VenueService venueService;
    private final VenueCacheSupport venueCacheSupport;
    private final TransactionTemplate transactionTemplate;

    public CourtService(
            CourtMapper courtMapper,
            VenueService venueService,
            VenueCacheSupport venueCacheSupport,
            PlatformTransactionManager transactionManager
    ) {
        this.courtMapper = courtMapper;
        this.venueService = venueService;
        this.venueCacheSupport = venueCacheSupport;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 查询指定场馆下的全部场地（所属商家或平台管理员均可读，含 FORCED_OFFLINE 场馆）。
     */
    public List<CourtSummary> listVenueCourts(AuthenticatedUser currentUser, Long venueId) {
        venueService.requireVenueReadableByMerchantOrAdmin(currentUser, venueId);
        try {
            return courtMapper.selectList(
                            Wrappers.lambdaQuery(CourtEntity.class)
                                    .eq(CourtEntity::getVenueId, venueId)
                    )
                    .stream()
                    .sorted(COURT_DISPLAY_COMPARATOR)
                    .map(CourtSummary::from)
                    .toList();
        } catch (DataAccessException exception) {
            log.error("查询场地列表失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new CourtServiceUnavailableException("场地服务暂不可用");
        }
    }

    /**
     * 查询指定场馆下的全部启用中场地，供场馆发现详情展示（内部只读复用）。
     */
    public List<CourtSummary> listActiveCourtsForDiscovery(Long venueId) {
        try {
            return courtMapper.selectList(
                            Wrappers.lambdaQuery(CourtEntity.class)
                                    .eq(CourtEntity::getVenueId, venueId)
                                    .eq(CourtEntity::getCourtStatus, CourtStatus.ACTIVE)
                    )
                    .stream()
                    .sorted(COURT_DISPLAY_COMPARATOR)
                    .map(CourtSummary::from)
                    .toList();
        } catch (DataAccessException exception) {
            log.error("查询公开可用场地失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new CourtServiceUnavailableException("场地服务暂不可用");
        }
    }

    /**
     * 为场馆新增场地：服务端按 (venueId, sportType) 自动生成 01、02... 递增编号。
     * 先在事务外向 user-service 解析商家归属，再开启短事务加行锁写入。
     */
    public CourtSummary createCourt(
            AuthenticatedUser currentUser,
            Long venueId,
            CourtCreateRequest request
    ) {
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);
        return transactionTemplate.execute(status -> {
            requireWritableVenue(merchantId, venueId, true);
            String sportType = normalizeAndValidateSportType(venueId, request.sportType());

            try {
                String nextCourtCode = generateNextCourtCode(venueId, sportType);

                CourtEntity entity = new CourtEntity();
                entity.setVenueId(venueId);
                entity.setCourtCode(nextCourtCode);
                entity.setSportType(sportType);
                entity.setCourtStatus(CourtStatus.ACTIVE);
                entity.setVersion(0L);

                try {
                    if (courtMapper.insert(entity) != 1) {
                        throw new CourtServiceUnavailableException("创建场地失败");
                    }
                } catch (DuplicateKeyException duplicateKeyException) {
                    throw new CourtStateConflictException("该运动类型下已存在相同编号的场地");
                }

                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return loadRequiredCourtSummary(venueId, entity.getCourtId());
            } catch (DataAccessException exception) {
                log.error("新增场地失败，venueId={}，错误类型={}",
                        venueId, exception.getClass().getSimpleName());
                throw new CourtServiceUnavailableException("场地服务暂不可用");
            }
        });
    }

    /**
     * 修改场地运动类型与可选编号；切换运动类型且未显式传入编号时自动顺延生成新编号。
     */
    public CourtSummary updateCourt(
            AuthenticatedUser currentUser,
            Long venueId,
            Long courtId,
            CourtUpdateRequest request
    ) {
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);
        return transactionTemplate.execute(status -> {
            requireWritableVenue(merchantId, venueId, true);
            String sportType = normalizeAndValidateSportType(venueId, request.sportType());

            try {
                CourtEntity existing = loadRequiredCourtEntity(venueId, courtId);
                boolean sportTypeChanged = !Objects.equals(existing.getSportType(), sportType);

                String rawCode = request.courtCode() == null ? "" : request.courtCode().trim();
                String targetCode;
                if (!rawCode.isEmpty()) {
                    targetCode = rawCode;
                } else if (sportTypeChanged) {
                    targetCode = generateNextCourtCode(venueId, sportType);
                } else {
                    targetCode = existing.getCourtCode();
                }

                LambdaUpdateWrapper<CourtEntity> update = Wrappers.lambdaUpdate(CourtEntity.class)
                        .eq(CourtEntity::getCourtId, courtId)
                        .eq(CourtEntity::getVenueId, venueId)
                        .eq(CourtEntity::getVersion, existing.getVersion())
                        .set(CourtEntity::getCourtCode, targetCode)
                        .set(CourtEntity::getSportType, sportType)
                        .setSql("version = version + 1");

                try {
                    if (courtMapper.update(null, update) != 1) {
                        throw new CourtStateConflictException("场地信息已被其他操作修改，请刷新后重试");
                    }
                } catch (DuplicateKeyException duplicateKeyException) {
                    throw new CourtStateConflictException("该运动类型下已存在相同编号的场地");
                }

                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return loadRequiredCourtSummary(venueId, courtId);
            } catch (DataAccessException exception) {
                log.error("更新场地信息失败，venueId={}，courtId={}，错误类型={}",
                        venueId, courtId, exception.getClass().getSimpleName());
                throw new CourtServiceUnavailableException("场地服务暂不可用");
            }
        });
    }

    /**
     * 启用或停用场地（ACTIVE <-> DISABLED，同状态幂等）。
     */
    public CourtSummary updateCourtStatus(
            AuthenticatedUser currentUser,
            Long venueId,
            Long courtId,
            CourtStatusUpdateRequest request
    ) {
        String targetStatus = request.courtStatus().trim();
        if (!CourtStatus.ALL.contains(targetStatus)) {
            throw new InvalidCourtRequestException("无效的场地状态: " + targetStatus);
        }
        Long merchantId = venueService.resolveActiveMerchantId(currentUser);

        return transactionTemplate.execute(status -> {
            requireWritableVenue(merchantId, venueId, false);
            try {
                CourtEntity existing = loadRequiredCourtEntity(venueId, courtId);
                if (Objects.equals(existing.getCourtStatus(), targetStatus)) {
                    return CourtSummary.from(existing);
                }

                LambdaUpdateWrapper<CourtEntity> update = Wrappers.lambdaUpdate(CourtEntity.class)
                        .eq(CourtEntity::getCourtId, courtId)
                        .eq(CourtEntity::getVenueId, venueId)
                        .eq(CourtEntity::getVersion, existing.getVersion())
                        .set(CourtEntity::getCourtStatus, targetStatus)
                        .setSql("version = version + 1");

                if (courtMapper.update(null, update) != 1) {
                    throw new CourtStateConflictException("场地状态已被其他操作修改，请刷新后重试");
                }

                venueCacheSupport.evictVenueAfterCommit(venueId, false);
                return loadRequiredCourtSummary(venueId, courtId);
            } catch (DataAccessException exception) {
                log.error("切换场地状态失败，venueId={}，courtId={}，错误类型={}",
                        venueId, courtId, exception.getClass().getSimpleName());
                throw new CourtServiceUnavailableException("场地服务暂不可用");
            }
        });
    }

    private void requireWritableVenue(Long merchantId, Long venueId, boolean lockVenueRow) {
        VenueEntity venue = lockVenueRow
                ? venueService.lockOwnedVenueForMerchantWrite(merchantId, venueId)
                : venueService.requireOwnedVenueForMerchantWrite(merchantId, venueId);
        if (VenueStatus.FORCED_OFFLINE.equals(venue.getVenueStatus())) {
            throw new CourtStateConflictException("场馆已被平台强制下架，暂不允许管理场地");
        }
    }

    private String generateNextCourtCode(Long venueId, String sportType) {
        List<CourtEntity> existing = courtMapper.selectList(
                Wrappers.lambdaQuery(CourtEntity.class)
                        .select(CourtEntity::getCourtCode)
                        .eq(CourtEntity::getVenueId, venueId)
                        .eq(CourtEntity::getSportType, sportType)
        );
        int maxNumber = 0;
        for (CourtEntity row : existing) {
            String code = row.getCourtCode();
            if (code != null && NUMERIC_CODE_PATTERN.matcher(code.trim()).matches()) {
                try {
                    int parsed = Integer.parseInt(code.trim());
                    if (parsed > maxNumber) {
                        maxNumber = parsed;
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略超出 int 范围的特殊数字编号
                }
            }
        }
        return String.format("%02d", maxNumber + 1);
    }

    private static int compareCourtCode(String codeA, String codeB) {
        String a = codeA == null ? "" : codeA.trim();
        String b = codeB == null ? "" : codeB.trim();
        boolean numA = NUMERIC_CODE_PATTERN.matcher(a).matches();
        boolean numB = NUMERIC_CODE_PATTERN.matcher(b).matches();
        if (numA && numB) {
            try {
                return Long.compare(Long.parseLong(a), Long.parseLong(b));
            } catch (NumberFormatException ignored) {
                return a.compareTo(b);
            }
        }
        if (numA != numB) {
            return numA ? -1 : 1;
        }
        return a.compareTo(b);
    }

    private String normalizeAndValidateSportType(Long venueId, String rawSportType) {
        String sportType = rawSportType == null ? "" : rawSportType.trim();
        if (!SportType.ALL.contains(sportType)) {
            throw new InvalidCourtRequestException("不支持的运动类型: " + sportType);
        }
        Set<String> venueSportTypes = venueService.getVenueSportTypes(venueId);
        if (!venueSportTypes.contains(sportType)) {
            throw new InvalidCourtRequestException("当前场馆未开通该运动类型: " + sportType);
        }
        return sportType;
    }

    private CourtEntity loadRequiredCourtEntity(Long venueId, Long courtId) {
        CourtEntity entity = courtMapper.selectOne(
                Wrappers.lambdaQuery(CourtEntity.class)
                        .eq(CourtEntity::getCourtId, courtId)
                        .eq(CourtEntity::getVenueId, venueId)
        );
        if (entity == null) {
            throw new CourtNotFoundException("场地不存在");
        }
        return entity;
    }

    /**
     * 校验指定场地属于该场馆并返回实体，供价格规则等子域复用。
     */
    public CourtEntity requireCourtInVenue(Long venueId, Long courtId) {
        try {
            return loadRequiredCourtEntity(venueId, courtId);
        } catch (DataAccessException exception) {
            log.error("校验场地归属失败，venueId={}，courtId={}，错误类型={}",
                    venueId, courtId, exception.getClass().getSimpleName());
            throw new CourtServiceUnavailableException("场地服务暂不可用");
        }
    }

    private CourtSummary loadRequiredCourtSummary(Long venueId, Long courtId) {
        CourtEntity entity = courtMapper.selectOne(
                Wrappers.lambdaQuery(CourtEntity.class)
                        .eq(CourtEntity::getCourtId, courtId)
                        .eq(CourtEntity::getVenueId, venueId)
        );
        if (entity == null) {
            throw new CourtServiceUnavailableException("读取场地记录失败");
        }
        return CourtSummary.from(entity);
    }
}
