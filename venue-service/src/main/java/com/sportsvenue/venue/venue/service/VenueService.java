package com.sportsvenue.venue.venue.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.audit.service.VenueAuditService;
import com.sportsvenue.venue.merchant.constant.MerchantStatus;
import com.sportsvenue.venue.merchant.dto.MerchantStatusChangedEvent;
import com.sportsvenue.venue.merchant.entity.MerchantEntity;
import com.sportsvenue.venue.merchant.mapper.MerchantMapper;
import com.sportsvenue.venue.merchant.support.UserMembershipClient;
import com.sportsvenue.venue.shared.support.VenueCacheSupport;
import com.sportsvenue.venue.venue.constant.SportType;
import com.sportsvenue.venue.venue.constant.VenueReviewDecision;
import com.sportsvenue.venue.venue.constant.VenueReviewStatus;
import com.sportsvenue.venue.venue.constant.VenueStatus;
import com.sportsvenue.venue.venue.dto.VenueForceOfflineRequest;
import com.sportsvenue.venue.venue.dto.VenueRestoreRequest;
import com.sportsvenue.venue.venue.dto.VenueRestoredEvent;
import com.sportsvenue.venue.venue.dto.VenueReviewRequest;
import com.sportsvenue.venue.venue.dto.VenueStatusUpdateRequest;
import com.sportsvenue.venue.venue.dto.VenueSummary;
import com.sportsvenue.venue.venue.dto.VenueUpsertRequest;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import com.sportsvenue.venue.venue.entity.VenueSportTypeEntity;
import com.sportsvenue.venue.venue.exception.InvalidVenueRequestException;
import com.sportsvenue.venue.venue.exception.VenueForbiddenException;
import com.sportsvenue.venue.venue.exception.VenueNotFoundException;
import com.sportsvenue.venue.venue.exception.VenueServiceUnavailableException;
import com.sportsvenue.venue.venue.exception.VenueStateConflictException;
import com.sportsvenue.venue.venue.mapper.VenueMapper;
import com.sportsvenue.venue.venue.mapper.VenueSportTypeMapper;
import com.sportsvenue.venue.venue.support.VenueSportTypeUsageChecker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 场馆基础信息管理、运营状态流转与平台审核/强下架/恢复服务。
 */
@Service
public class VenueService {

    private static final Logger log = LoggerFactory.getLogger(VenueService.class);

    private static final String DEFAULT_ZONE_ID = "Asia/Shanghai";
    private static final String ROLE_MERCHANT = "MERCHANT";
    private static final String ROLE_PLATFORM_ADMIN = "PLATFORM_ADMIN";
    private static final String TARGET_TYPE_VENUE = "VENUE";
    private static final String ACTION_REVIEW_APPROVE = "VENUE_REVIEW_APPROVE";
    private static final String ACTION_REVIEW_REJECT = "VENUE_REVIEW_REJECT";
    private static final String ACTION_FORCE_OFFLINE = "VENUE_FORCE_OFFLINE";
    private static final String ACTION_RESTORE = "VENUE_RESTORE";

    private final VenueMapper venueMapper;
    private final VenueSportTypeMapper venueSportTypeMapper;
    private final MerchantMapper merchantMapper;
    private final UserMembershipClient userMembershipClient;
    private final VenueAuditService auditService;
    private final List<VenueSportTypeUsageChecker> sportTypeUsageCheckers;
    private final ApplicationEventPublisher eventPublisher;
    private final VenueCacheSupport venueCacheSupport;
    private final TransactionTemplate transactionTemplate;

    public VenueService(
            VenueMapper venueMapper,
            VenueSportTypeMapper venueSportTypeMapper,
            MerchantMapper merchantMapper,
            UserMembershipClient userMembershipClient,
            VenueAuditService auditService,
            List<VenueSportTypeUsageChecker> sportTypeUsageCheckers,
            ApplicationEventPublisher eventPublisher,
            VenueCacheSupport venueCacheSupport,
            PlatformTransactionManager transactionManager
    ) {
        this.venueMapper = venueMapper;
        this.venueSportTypeMapper = venueSportTypeMapper;
        this.merchantMapper = merchantMapper;
        this.userMembershipClient = userMembershipClient;
        this.auditService = auditService;
        this.sportTypeUsageCheckers = sportTypeUsageCheckers;
        this.eventPublisher = eventPublisher;
        this.venueCacheSupport = venueCacheSupport;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 商家新增场馆：要求 MERCHANT 角色且所属商家为 ACTIVE，初始为 PENDING + OFFLINE。
     * 先在事务外完成远程商家成员解析与参数规范化，再开启短事务写入。
     */
    public VenueSummary createVenue(AuthenticatedUser currentUser, VenueUpsertRequest request) {
        Long merchantId = resolveActiveMerchantId(currentUser);
        NormalizedVenueInput input = normalizeUpsertInput(request);

        return transactionTemplate.execute(status -> {
            requireActiveMerchantStatus(merchantId);
            try {
                VenueEntity entity = new VenueEntity();
                entity.setMerchantId(merchantId);
                entity.setVenueName(input.venueName());
                entity.setDescription(input.description());
                entity.setContactPhone(input.contactPhone());
                entity.setProvince(input.province());
                entity.setCity(input.city());
                entity.setDistrict(input.district());
                entity.setAddress(input.address());
                entity.setZoneId(input.zoneId());
                entity.setReviewStatus(VenueReviewStatus.PENDING);
                entity.setVenueStatus(VenueStatus.OFFLINE);
                entity.setVersion(0L);

                if (venueMapper.insert(entity) != 1) {
                    throw new VenueServiceUnavailableException("创建场馆失败");
                }

                insertSportTypes(entity.getVenueId(), input.sportTypes());
                venueCacheSupport.evictVenueAfterCommit(entity.getVenueId(), true);
                return loadRequiredVenueSummary(entity.getVenueId());
            } catch (DataAccessException exception) {
                log.error("新增场馆失败，merchantId={}，错误类型={}",
                        merchantId, exception.getClass().getSimpleName());
                throw new VenueServiceUnavailableException("场馆服务暂不可用");
            }
        });
    }

    /**
     * 分页查询当前商家名下场馆列表。
     */
    public PageResult<VenueSummary> listMyVenues(AuthenticatedUser currentUser, int page, int pageSize) {
        Long merchantId = resolveMerchantId(currentUser, false);
        try {
            LambdaQueryWrapper<VenueEntity> query = Wrappers.lambdaQuery(VenueEntity.class)
                    .eq(VenueEntity::getMerchantId, merchantId)
                    .orderByDesc(VenueEntity::getCreatedAt);
            Page<VenueEntity> mpPage = new Page<>(page, pageSize);
            Page<VenueEntity> result = venueMapper.selectPage(mpPage, query);
            return toVenueSummaryPage(result);
        } catch (DataAccessException exception) {
            log.error("查询商家场馆列表失败，merchantId={}，错误类型={}",
                    merchantId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 商家编辑场馆基础信息：
     * - 普通资料（description、contactPhone、zoneId）变更：APPROVED 保持不变，REJECTED 重置为 PENDING；
     * - 重要信息（venueName、省市区地址、sportTypes 集合）变更：APPROVED/REJECTED 均重置为 PENDING，且保持原 venueStatus；
     * - 任何修改均不可解除 FORCED_OFFLINE。
     */
    public VenueSummary updateVenue(
            AuthenticatedUser currentUser,
            Long venueId,
            VenueUpsertRequest request
    ) {
        Long merchantId = resolveActiveMerchantId(currentUser);
        NormalizedVenueInput input = normalizeUpsertInput(request);

        return transactionTemplate.execute(status -> {
            requireActiveMerchantStatus(merchantId);
            try {
                VenueEntity existing = loadOwnedVenue(venueId, merchantId);
                List<String> existingSportTypes = loadSportTypes(venueId);

                boolean sportTypesChanged = !Set.copyOf(existingSportTypes).equals(Set.copyOf(input.sportTypes()));
                if (sportTypesChanged) {
                    Set<String> targetSet = Set.copyOf(input.sportTypes());
                    Set<String> removed = new HashSet<>(existingSportTypes);
                    removed.removeAll(targetSet);
                    if (!removed.isEmpty()) {
                        Set<String> usedRemoved = new HashSet<>();
                        for (VenueSportTypeUsageChecker checker : sportTypeUsageCheckers) {
                            usedRemoved.addAll(checker.findUsedSportTypes(venueId, removed));
                        }
                        if (!usedRemoved.isEmpty()) {
                            List<String> orderedUsed = SportType.ORDERED_ALL.stream()
                                    .filter(usedRemoved::contains)
                                    .toList();
                            throw new VenueStateConflictException(
                                    "以下运动类型仍被场地或价格规则引用，请先调整对应配置后再移除: " + String.join("、", orderedUsed)
                            );
                        }
                    }
                }
                boolean keyFieldChanged = isKeyFieldChanged(existing, input, sportTypesChanged);

                String targetReviewStatus = existing.getReviewStatus();
                if (VenueReviewStatus.REJECTED.equals(existing.getReviewStatus())
                        || (VenueReviewStatus.APPROVED.equals(existing.getReviewStatus()) && keyFieldChanged)) {
                    targetReviewStatus = VenueReviewStatus.PENDING;
                }

                LambdaUpdateWrapper<VenueEntity> update = Wrappers.lambdaUpdate(VenueEntity.class)
                        .eq(VenueEntity::getVenueId, venueId)
                        .eq(VenueEntity::getVersion, existing.getVersion())
                        .set(VenueEntity::getVenueName, input.venueName())
                        .set(VenueEntity::getDescription, input.description())
                        .set(VenueEntity::getContactPhone, input.contactPhone())
                        .set(VenueEntity::getProvince, input.province())
                        .set(VenueEntity::getCity, input.city())
                        .set(VenueEntity::getDistrict, input.district())
                        .set(VenueEntity::getAddress, input.address())
                        .set(VenueEntity::getZoneId, input.zoneId())
                        .set(VenueEntity::getReviewStatus, targetReviewStatus)
                        .setSql("version = version + 1");
                if (!VenueStatus.FORCED_OFFLINE.equals(existing.getVenueStatus())
                        && VenueReviewStatus.PENDING.equals(targetReviewStatus)
                        && !VenueReviewStatus.PENDING.equals(existing.getReviewStatus())) {
                    update.set(VenueEntity::getStatusReason, null);
                }

                if (venueMapper.update(null, update) != 1) {
                    throw new VenueStateConflictException("场馆信息已被其他操作修改，请刷新后重试");
                }

                if (sportTypesChanged) {
                    venueSportTypeMapper.delete(
                            Wrappers.lambdaQuery(VenueSportTypeEntity.class)
                                    .eq(VenueSportTypeEntity::getVenueId, venueId)
                    );
                    insertSportTypes(venueId, input.sportTypes());
                }

                venueCacheSupport.evictVenueAfterCommit(venueId, true);
                return loadRequiredVenueSummary(venueId);
            } catch (DataAccessException exception) {
                log.error("更新场馆信息失败，venueId={}，错误类型={}",
                        venueId, exception.getClass().getSimpleName());
                throw new VenueServiceUnavailableException("场馆服务暂不可用");
            }
        });
    }

    /**
     * 商家切换场馆运营状态（OFFLINE / OPEN / PAUSED）：
     * 仅当 review_status=APPROVED、所属商家 ACTIVE 且当前非 FORCED_OFFLINE 时允许切换。
     */
    public VenueSummary updateVenueStatus(
            AuthenticatedUser currentUser,
            Long venueId,
            VenueStatusUpdateRequest request
    ) {
        String targetStatus = request.venueStatus().trim();
        if (!VenueStatus.MERCHANT_ALLOWED.contains(targetStatus)) {
            throw new InvalidVenueRequestException("无效的场馆运营状态: " + targetStatus);
        }
        Long merchantId = resolveActiveMerchantId(currentUser);

        return transactionTemplate.execute(status -> {
            requireActiveMerchantStatus(merchantId);
            try {
                VenueEntity existing = loadOwnedVenue(venueId, merchantId);

                if (VenueStatus.FORCED_OFFLINE.equals(existing.getVenueStatus())) {
                    throw new VenueStateConflictException("场馆已被平台强制下架，需由平台管理员恢复后才可调整状态");
                }
                if (!VenueReviewStatus.APPROVED.equals(existing.getReviewStatus())) {
                    throw new VenueStateConflictException("场馆尚未通过平台审核，暂不允许切换营业状态");
                }
                if (Objects.equals(existing.getVenueStatus(), targetStatus)) {
                    return toSingleVenueSummary(existing);
                }

                LambdaUpdateWrapper<VenueEntity> update = Wrappers.lambdaUpdate(VenueEntity.class)
                        .eq(VenueEntity::getVenueId, venueId)
                        .eq(VenueEntity::getVersion, existing.getVersion())
                        .set(VenueEntity::getVenueStatus, targetStatus)
                        .setSql("version = version + 1");
                if (venueMapper.update(null, update) != 1) {
                    throw new VenueStateConflictException("场馆状态已被其他操作修改，请刷新后重试");
                }

                venueCacheSupport.evictVenueAfterCommit(venueId, true);
                return loadRequiredVenueSummary(venueId);
            } catch (DataAccessException exception) {
                log.error("切换场馆运营状态失败，venueId={}，错误类型={}",
                        venueId, exception.getClass().getSimpleName());
                throw new VenueServiceUnavailableException("场馆服务暂不可用");
            }
        });
    }

    /**
     * 平台管理员分页查询场馆列表，支持按商家 ID、审核状态与运营状态筛选。
     */
    public PageResult<VenueSummary> listAdminVenues(
            int page,
            int pageSize,
            Long merchantId,
            String reviewStatus,
            String venueStatus
    ) {
        String normalizedReviewStatus = normalizeOptionalEnum(
                reviewStatus, VenueReviewStatus.ALL, "无效的审核状态筛选参数");
        String normalizedVenueStatus = normalizeOptionalEnum(
                venueStatus, VenueStatus.ALL, "无效的运营状态筛选参数");

        try {
            LambdaQueryWrapper<VenueEntity> query = Wrappers.lambdaQuery(VenueEntity.class)
                    .eq(merchantId != null, VenueEntity::getMerchantId, merchantId)
                    .eq(normalizedReviewStatus != null, VenueEntity::getReviewStatus, normalizedReviewStatus)
                    .eq(normalizedVenueStatus != null, VenueEntity::getVenueStatus, normalizedVenueStatus)
                    .orderByDesc(VenueEntity::getCreatedAt);
            Page<VenueEntity> mpPage = new Page<>(page, pageSize);
            Page<VenueEntity> result = venueMapper.selectPage(mpPage, query);
            return toVenueSummaryPage(result);
        } catch (DataAccessException exception) {
            log.error("平台查询场馆列表失败，错误类型={}", exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 平台管理员审核场馆（APPROVE / REJECT）。
     */
    @Transactional(rollbackFor = Exception.class)
    public VenueSummary reviewVenue(
            AuthenticatedUser admin,
            Long venueId,
            VenueReviewRequest request
    ) {
        String decision = request.decision().trim();
        String reason = request.reason().trim();

        try {
            VenueEntity existing = loadRequiredVenueEntity(venueId);
            String targetReviewStatus = VenueReviewDecision.APPROVE.equals(decision)
                    ? VenueReviewStatus.APPROVED
                    : VenueReviewStatus.REJECTED;
            String auditAction = VenueReviewDecision.APPROVE.equals(decision)
                    ? ACTION_REVIEW_APPROVE
                    : ACTION_REVIEW_REJECT;

            if (Objects.equals(existing.getReviewStatus(), targetReviewStatus)) {
                return toSingleVenueSummary(existing);
            }
            if (!VenueReviewStatus.PENDING.equals(existing.getReviewStatus())) {
                throw new VenueStateConflictException("当前场馆审核状态不允许重复审核");
            }

            long beforeVersion = existing.getVersion();
            long afterVersion = beforeVersion + 1;
            String nextStatusReason = VenueReviewDecision.APPROVE.equals(decision)
                    ? (VenueStatus.FORCED_OFFLINE.equals(existing.getVenueStatus()) ? existing.getStatusReason() : null)
                    : reason;
            LambdaUpdateWrapper<VenueEntity> update = Wrappers.lambdaUpdate(VenueEntity.class)
                    .eq(VenueEntity::getVenueId, venueId)
                    .eq(VenueEntity::getVersion, beforeVersion)
                    .set(VenueEntity::getReviewStatus, targetReviewStatus)
                    .set(VenueEntity::getStatusReason, nextStatusReason)
                    .setSql("version = version + 1");
            if (venueMapper.update(null, update) != 1) {
                throw new VenueStateConflictException("场馆状态已被其他操作修改，请刷新后重试");
            }

            auditService.recordSuccess(
                    admin.userId(),
                    auditAction,
                    TARGET_TYPE_VENUE,
                    venueId.toString(),
                    beforeVersion,
                    afterVersion,
                    reason
            );
            venueCacheSupport.evictVenueAfterCommit(venueId, true);
            return loadRequiredVenueSummary(venueId);
        } catch (DataAccessException exception) {
            log.error("平台审核场馆失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 平台管理员强制下架场馆：将 venue_status 置为 FORCED_OFFLINE（已为该状态幂等）。
     */
    @Transactional(rollbackFor = Exception.class)
    public VenueSummary forceOfflineVenue(
            AuthenticatedUser admin,
            Long venueId,
            VenueForceOfflineRequest request
    ) {
        String reason = request.reason().trim();

        try {
            VenueEntity existing = loadRequiredVenueEntity(venueId);
            if (VenueStatus.FORCED_OFFLINE.equals(existing.getVenueStatus())) {
                return toSingleVenueSummary(existing);
            }

            updateVenueStatusWithAudit(
                    admin.userId(),
                    existing,
                    VenueStatus.FORCED_OFFLINE,
                    reason,
                    ACTION_FORCE_OFFLINE,
                    reason
            );
            venueCacheSupport.evictVenueAfterCommit(venueId, true);
            return loadRequiredVenueSummary(venueId);
        } catch (DataAccessException exception) {
            log.error("平台强制下架场馆失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 平台管理员恢复强制下架场馆：仅可将 FORCED_OFFLINE 恢复为 OFFLINE。
     */
    @Transactional(rollbackFor = Exception.class)
    public VenueSummary restoreVenue(
            AuthenticatedUser admin,
            Long venueId,
            VenueRestoreRequest request
    ) {
        String reason = request.reason().trim();

        try {
            VenueEntity existing = venueMapper.selectByIdForUpdate(venueId);
            if (existing == null) {
                throw new VenueNotFoundException("场馆不存在");
            }
            if (!VenueStatus.FORCED_OFFLINE.equals(existing.getVenueStatus())) {
                throw new VenueStateConflictException("仅处于平台强制下架状态的场馆可执行恢复操作");
            }

            updateVenueStatusWithAudit(
                    admin.userId(),
                    existing,
                    VenueStatus.OFFLINE,
                    null,
                    ACTION_RESTORE,
                    reason
            );
            eventPublisher.publishEvent(new VenueRestoredEvent(venueId, admin.userId(), reason));
            venueCacheSupport.evictVenueAfterCommit(venueId, true);
            return loadRequiredVenueSummary(venueId);
        } catch (DataAccessException exception) {
            log.error("平台恢复场馆失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    private void updateVenueStatusWithAudit(
            Long operatorUserId,
            VenueEntity existing,
            String targetVenueStatus,
            String targetStatusReason,
            String action,
            String reason
    ) {
        long beforeVersion = existing.getVersion();
        long afterVersion = beforeVersion + 1;
        LambdaUpdateWrapper<VenueEntity> update = Wrappers.lambdaUpdate(VenueEntity.class)
                .eq(VenueEntity::getVenueId, existing.getVenueId())
                .eq(VenueEntity::getVersion, beforeVersion)
                .set(VenueEntity::getVenueStatus, targetVenueStatus)
                .set(VenueEntity::getStatusReason, targetStatusReason)
                .setSql("version = version + 1");
        if (venueMapper.update(null, update) != 1) {
            throw new VenueStateConflictException("场馆状态已被其他操作修改，请刷新后重试");
        }
        auditService.recordSuccess(
                operatorUserId,
                action,
                TARGET_TYPE_VENUE,
                existing.getVenueId().toString(),
                beforeVersion,
                afterVersion,
                reason
        );
    }

    /**
     * 校验当前用户是否有权只读查看指定场馆（所属商家或平台管理员），供场地/排期等子域复用。
     */
    public VenueEntity requireVenueReadableByMerchantOrAdmin(AuthenticatedUser currentUser, Long venueId) {
        try {
            if (currentUser.hasAnyRole(ROLE_PLATFORM_ADMIN)) {
                return loadRequiredVenueEntity(venueId);
            }
            Long merchantId = resolveMerchantId(currentUser, false);
            return loadOwnedVenue(venueId, merchantId);
        } catch (DataAccessException exception) {
            log.error("校验场馆只读权限失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 在事务外校验商家角色并向 user-service 查询当前生效的商家主体 ID（不占用数据库连接）。
     */
    public Long resolveActiveMerchantId(AuthenticatedUser currentUser) {
        if (!currentUser.hasAnyRole(ROLE_MERCHANT)) {
            throw new VenueForbiddenException("仅认证商家可执行该操作");
        }
        return userMembershipClient.getActiveMerchantId(currentUser.userId())
                .orElseThrow(() -> new VenueForbiddenException("当前账号未绑定有效商家主体"));
    }

    /**
     * 校验当前商家成员是否有权修改指定场馆下的子资源（要求商家为 ACTIVE 且场馆归属一致；纯本地 DB 校验，零 HTTP）。
     */
    public VenueEntity requireOwnedVenueForMerchantWrite(Long merchantId, Long venueId) {
        requireActiveMerchantStatus(merchantId);
        try {
            return loadOwnedVenue(venueId, merchantId);
        } catch (DataAccessException exception) {
            log.error("校验场馆写入权限失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 在当前事务内行级锁定场馆记录并校验所属商家写权限（纯本地 DB 校验，零 HTTP）。
     */
    public VenueEntity lockOwnedVenueForMerchantWrite(Long merchantId, Long venueId) {
        requireActiveMerchantStatus(merchantId);
        try {
            VenueEntity entity = venueMapper.selectByIdForUpdate(venueId);
            if (entity == null) {
                throw new VenueNotFoundException("场馆不存在");
            }
            if (!Objects.equals(entity.getMerchantId(), merchantId)) {
                throw new VenueForbiddenException("无权操作其他商家的场馆");
            }
            return entity;
        } catch (DataAccessException exception) {
            log.error("锁定并校验场馆写入权限失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 监听商家主体停用/恢复事件，事务提交后批量失效该商家旗下全部场馆及公开列表缓存。
     */
    @EventListener
    public void onMerchantStatusChanged(MerchantStatusChangedEvent event) {
        if (event == null || event.merchantId() == null) {
            return;
        }
        List<Long> venueIds = venueMapper.selectList(
                        Wrappers.lambdaQuery(VenueEntity.class)
                                .select(VenueEntity::getVenueId)
                                .eq(VenueEntity::getMerchantId, event.merchantId())
                )
                .stream()
                .map(VenueEntity::getVenueId)
                .toList();
        venueCacheSupport.evictVenuesAfterCommit(venueIds, true);
    }

    /**
     * 查询场馆已支持的运动类型编码集合。
     */
    public Set<String> getVenueSportTypes(Long venueId) {
        try {
            return Set.copyOf(loadSportTypes(venueId));
        } catch (DataAccessException exception) {
            log.error("查询场馆运动类型失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    /**
     * 按标准顺序查询场馆已支持的运动类型列表（内部只读复用）。
     */
    public List<String> getOrderedVenueSportTypes(Long venueId) {
        try {
            return loadSportTypes(venueId);
        } catch (DataAccessException exception) {
            log.error("查询场馆有序运动类型失败，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    private Long resolveMerchantId(AuthenticatedUser currentUser, boolean requireActiveMerchant) {
        Long merchantId = resolveActiveMerchantId(currentUser);
        if (requireActiveMerchant) {
            requireActiveMerchantStatus(merchantId);
        }
        return merchantId;
    }

    private void requireActiveMerchantStatus(Long merchantId) {
        try {
            MerchantEntity merchant = merchantMapper.selectById(merchantId);
            if (merchant == null || !MerchantStatus.ACTIVE.equals(merchant.getMerchantStatus())) {
                throw new VenueForbiddenException("当前商家主体未处于正常营业状态，无法操作场馆");
            }
        } catch (DataAccessException exception) {
            log.error("查询商家主体状态失败，merchantId={}，错误类型={}",
                    merchantId, exception.getClass().getSimpleName());
            throw new VenueServiceUnavailableException("场馆服务暂不可用");
        }
    }

    private VenueEntity loadRequiredVenueEntity(Long venueId) {
        VenueEntity entity = venueMapper.selectById(venueId);
        if (entity == null) {
            throw new VenueNotFoundException("场馆不存在");
        }
        return entity;
    }

    private VenueEntity loadOwnedVenue(Long venueId, Long merchantId) {
        VenueEntity entity = loadRequiredVenueEntity(venueId);
        if (!Objects.equals(entity.getMerchantId(), merchantId)) {
            throw new VenueForbiddenException("无权操作其他商家的场馆");
        }
        return entity;
    }

    /**
     * 将场馆实体转换为场馆摘要响应（内部只读复用）。
     */
    public VenueSummary toVenueSummary(VenueEntity entity) {
        return toSingleVenueSummary(entity);
    }

    /**
     * 复用已查出的商家名称构造场馆摘要，避免重复查询 merchant 表。
     */
    public VenueSummary toVenueSummary(VenueEntity entity, String merchantName) {
        return VenueSummary.from(
                entity,
                merchantName == null ? "" : merchantName,
                loadSportTypes(entity.getVenueId())
        );
    }

    /**
     * 将场馆分页实体结果转换为场馆摘要分页响应（内部只读复用）。
     */
    public PageResult<VenueSummary> buildVenueSummaryPage(Page<VenueEntity> pageResult) {
        return toVenueSummaryPage(pageResult);
    }

    private VenueSummary loadRequiredVenueSummary(Long venueId) {
        VenueEntity entity = venueMapper.selectById(venueId);
        if (entity == null) {
            throw new VenueServiceUnavailableException("读取场馆记录失败");
        }
        return toSingleVenueSummary(entity);
    }

    private VenueSummary toSingleVenueSummary(VenueEntity entity) {
        Map<Long, String> merchantNames = loadMerchantNamesMap(List.of(entity.getMerchantId()));
        return VenueSummary.from(
                entity,
                merchantNames.getOrDefault(entity.getMerchantId(), ""),
                loadSportTypes(entity.getVenueId())
        );
    }

    private PageResult<VenueSummary> toVenueSummaryPage(Page<VenueEntity> pageResult) {
        List<VenueEntity> records = pageResult.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(List.of(), pageResult.getCurrent(), pageResult.getSize(), pageResult.getTotal());
        }
        List<Long> venueIds = records.stream().map(VenueEntity::getVenueId).toList();
        List<Long> merchantIds = records.stream().map(VenueEntity::getMerchantId).distinct().toList();
        Map<Long, List<String>> sportTypesMap = loadSportTypesMap(venueIds);
        Map<Long, String> merchantNamesMap = loadMerchantNamesMap(merchantIds);
        List<VenueSummary> items = records.stream()
                .map(entity -> VenueSummary.from(
                        entity,
                        merchantNamesMap.getOrDefault(entity.getMerchantId(), ""),
                        sportTypesMap.getOrDefault(entity.getVenueId(), List.of())
                ))
                .toList();
        return new PageResult<>(items, pageResult.getCurrent(), pageResult.getSize(), pageResult.getTotal());
    }

    private Map<Long, String> loadMerchantNamesMap(List<Long> merchantIds) {
        if (merchantIds.isEmpty()) {
            return Map.of();
        }
        List<MerchantEntity> merchants = merchantMapper.selectBatchIds(merchantIds);
        Map<Long, String> result = new HashMap<>(merchants.size());
        for (MerchantEntity merchant : merchants) {
            result.put(merchant.getMerchantId(), merchant.getBusinessName());
        }
        return result;
    }

    private List<String> loadSportTypes(Long venueId) {
        return loadSportTypesMap(List.of(venueId)).getOrDefault(venueId, List.of());
    }

    private Map<Long, List<String>> loadSportTypesMap(List<Long> venueIds) {
        if (venueIds.isEmpty()) {
            return Map.of();
        }
        List<VenueSportTypeEntity> rows = venueSportTypeMapper.selectList(
                Wrappers.lambdaQuery(VenueSportTypeEntity.class)
                        .in(VenueSportTypeEntity::getVenueId, venueIds)
        );
        Map<Long, Set<String>> grouped = new HashMap<>();
        for (VenueSportTypeEntity row : rows) {
            grouped.computeIfAbsent(row.getVenueId(), key -> new HashSet<>()).add(row.getSportType());
        }
        Map<Long, List<String>> ordered = new HashMap<>(grouped.size());
        for (Map.Entry<Long, Set<String>> entry : grouped.entrySet()) {
            Set<String> set = entry.getValue();
            ordered.put(entry.getKey(), SportType.ORDERED_ALL.stream().filter(set::contains).toList());
        }
        return ordered;
    }

    private void insertSportTypes(Long venueId, List<String> sportTypes) {
        for (String sportType : sportTypes) {
            VenueSportTypeEntity row = new VenueSportTypeEntity();
            row.setVenueId(venueId);
            row.setSportType(sportType);
            if (venueSportTypeMapper.insert(row) != 1) {
                throw new VenueServiceUnavailableException("保存场馆运动类型失败");
            }
        }
    }

    private NormalizedVenueInput normalizeUpsertInput(VenueUpsertRequest request) {
        String venueName = request.venueName().trim();
        String description = request.description() == null ? "" : request.description().trim();
        String contactPhone = request.contactPhone().trim();
        String province = request.province().trim();
        String city = request.city().trim();
        String district = request.district() == null ? "" : request.district().trim();
        String address = request.address().trim();
        String zoneId = normalizeZoneId(request.zoneId());
        List<String> sportTypes = normalizeSportTypes(request.sportTypes());
        return new NormalizedVenueInput(
                venueName,
                sportTypes,
                description,
                contactPhone,
                province,
                city,
                district,
                address,
                zoneId
        );
    }

    private List<String> normalizeSportTypes(List<String> raw) {
        Set<String> selected = new HashSet<>();
        for (String item : raw) {
            String trimmed = item == null ? "" : item.trim();
            if (!SportType.ALL.contains(trimmed)) {
                throw new InvalidVenueRequestException("不支持的运动类型: " + trimmed);
            }
            selected.add(trimmed);
        }
        if (selected.isEmpty()) {
            throw new InvalidVenueRequestException("至少选择一种运动类型");
        }
        return SportType.ORDERED_ALL.stream().filter(selected::contains).toList();
    }

    private String normalizeZoneId(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_ZONE_ID;
        }
        String trimmed = raw.trim();
        try {
            ZoneId.of(trimmed);
            return trimmed;
        } catch (DateTimeException exception) {
            throw new InvalidVenueRequestException("无效的 IANA 时区标识: " + trimmed);
        }
    }

    private String normalizeOptionalEnum(String value, Set<String> allowed, String errorPrefix) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (!allowed.contains(trimmed)) {
            throw new InvalidVenueRequestException(errorPrefix + ": " + trimmed);
        }
        return trimmed;
    }

    private boolean isKeyFieldChanged(
            VenueEntity existing,
            NormalizedVenueInput input,
            boolean sportTypesChanged
    ) {
        String existingDistrict = existing.getDistrict() == null ? "" : existing.getDistrict();
        return sportTypesChanged
                || !Objects.equals(existing.getVenueName(), input.venueName())
                || !Objects.equals(existing.getProvince(), input.province())
                || !Objects.equals(existing.getCity(), input.city())
                || !Objects.equals(existingDistrict, input.district())
                || !Objects.equals(existing.getAddress(), input.address());
    }

    private record NormalizedVenueInput(
            String venueName,
            List<String> sportTypes,
            String description,
            String contactPhone,
            String province,
            String city,
            String district,
            String address,
            String zoneId
    ) {
    }
}
