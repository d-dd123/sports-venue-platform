package com.sportsvenue.venue.appeal.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.appeal.constant.AppealReviewDecision;
import com.sportsvenue.venue.appeal.constant.AppealStatus;
import com.sportsvenue.venue.appeal.constant.AppealTargetType;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealCreateRequest;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealReviewRequest;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealSummary;
import com.sportsvenue.venue.appeal.entity.GovernanceAppealEntity;
import com.sportsvenue.venue.appeal.exception.AppealForbiddenException;
import com.sportsvenue.venue.appeal.exception.AppealNotFoundException;
import com.sportsvenue.venue.appeal.exception.AppealServiceUnavailableException;
import com.sportsvenue.venue.appeal.exception.AppealStateConflictException;
import com.sportsvenue.venue.appeal.exception.InvalidAppealRequestException;
import com.sportsvenue.venue.appeal.mapper.GovernanceAppealMapper;
import com.sportsvenue.venue.audit.service.VenueAuditService;
import com.sportsvenue.venue.merchant.constant.MerchantStatus;
import com.sportsvenue.venue.merchant.dto.MerchantRestoredEvent;
import com.sportsvenue.venue.merchant.dto.MerchantStatusUpdateRequest;
import com.sportsvenue.venue.merchant.entity.MerchantEntity;
import com.sportsvenue.venue.merchant.mapper.MerchantMapper;
import com.sportsvenue.venue.merchant.service.MerchantService;
import com.sportsvenue.venue.merchant.support.UserMembershipClient;
import com.sportsvenue.venue.venue.constant.VenueStatus;
import com.sportsvenue.venue.venue.dto.VenueRestoreRequest;
import com.sportsvenue.venue.venue.dto.VenueRestoredEvent;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import com.sportsvenue.venue.venue.mapper.VenueMapper;
import com.sportsvenue.venue.venue.service.VenueService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 平台治理申诉服务（统一处理商家停用申诉与场馆强下架整改申诉）。
 */
@Service
public class GovernanceAppealService {

    private static final Logger log = LoggerFactory.getLogger(GovernanceAppealService.class);

    private static final String ROLE_MERCHANT = "MERCHANT";
    private static final String TARGET_TYPE_APPEAL = "APPEAL";
    private static final String ACTION_SUBMIT = "APPEAL_SUBMIT";
    private static final String ACTION_APPROVE = "APPEAL_APPROVE";
    private static final String ACTION_REJECT = "APPEAL_REJECT";
    private static final String ACTION_AUTO_CLOSE = "APPEAL_AUTO_CLOSE";

    private final GovernanceAppealMapper appealMapper;
    private final MerchantMapper merchantMapper;
    private final VenueMapper venueMapper;
    private final UserMembershipClient userMembershipClient;
    private final MerchantService merchantService;
    private final VenueService venueService;
    private final VenueAuditService auditService;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public GovernanceAppealService(
            GovernanceAppealMapper appealMapper,
            MerchantMapper merchantMapper,
            VenueMapper venueMapper,
            UserMembershipClient userMembershipClient,
            MerchantService merchantService,
            VenueService venueService,
            VenueAuditService auditService,
            Clock applicationClock,
            PlatformTransactionManager transactionManager
    ) {
        this.appealMapper = appealMapper;
        this.merchantMapper = merchantMapper;
        this.venueMapper = venueMapper;
        this.userMembershipClient = userMembershipClient;
        this.merchantService = merchantService;
        this.venueService = venueService;
        this.auditService = auditService;
        this.clock = applicationClock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 商家提交治理申诉：
     * - MERCHANT 申诉：仅允许 DISABLED 商家提交；
     * - VENUE 申诉：所属商家必须处于 ACTIVE，且目标场馆处于 FORCED_OFFLINE；
     * - 数据库唯一约束保证同一目标同时最多存在一条 PENDING 申诉；
     * - 先在事务外调用 user-service 解析商家归属，再开启短事务落库。
     */
    public GovernanceAppealSummary submitAppeal(
            AuthenticatedUser currentUser,
            GovernanceAppealCreateRequest request
    ) {
        if (!currentUser.hasAnyRole(ROLE_MERCHANT)) {
            throw new AppealForbiddenException("仅认证商家账号可访问申诉功能");
        }
        String targetType = request.targetType().trim();
        String appealContent = request.appealContent().trim();
        String contactName = trimToNull(request.contactName());
        String contactPhone = trimToNull(request.contactPhone());
        Optional<Long> activeMerchantId = userMembershipClient.getActiveMerchantId(currentUser.userId());

        return transactionTemplate.execute(status -> {
            MerchantEntity merchant = resolveCurrentMerchantInDb(currentUser.userId(), activeMerchantId);
            try {
                Long targetId;
                Long venueId = null;
                String reasonSnapshot;
                VenueEntity venue = null;

                if (AppealTargetType.MERCHANT.equals(targetType)) {
                    if (request.venueId() != null) {
                        throw new InvalidAppealRequestException("商家停用申诉无需指定场馆 ID");
                    }
                    if (!MerchantStatus.DISABLED.equals(merchant.getMerchantStatus())) {
                        throw new AppealStateConflictException("当前商家主体未处于停用状态，无需提交停用申诉");
                    }
                    targetId = merchant.getMerchantId();
                    reasonSnapshot = trimToNull(merchant.getReviewReason());
                } else {
                    if (request.venueId() == null) {
                        throw new InvalidAppealRequestException("场馆强下架申诉必须指定场馆 ID");
                    }
                    if (MerchantStatus.DISABLED.equals(merchant.getMerchantStatus())) {
                        throw new AppealStateConflictException(
                                "当前商家主体已被停用，请先提交并完成商家恢复申诉，再处理旗下场馆"
                        );
                    }
                    venue = venueMapper.selectById(request.venueId());
                    if (venue == null) {
                        throw new AppealNotFoundException("场馆不存在");
                    }
                    if (!Objects.equals(venue.getMerchantId(), merchant.getMerchantId())) {
                        throw new AppealForbiddenException("无权对该场馆提交申诉");
                    }
                    if (!VenueStatus.FORCED_OFFLINE.equals(venue.getVenueStatus())) {
                        throw new AppealStateConflictException("仅处于平台强制下架状态的场馆可提交整改申诉");
                    }
                    targetId = venue.getVenueId();
                    venueId = venue.getVenueId();
                    reasonSnapshot = trimToNull(venue.getStatusReason());
                }

                boolean pendingExists = appealMapper.selectCount(
                        Wrappers.lambdaQuery(GovernanceAppealEntity.class)
                                .eq(GovernanceAppealEntity::getTargetType, targetType)
                                .eq(GovernanceAppealEntity::getTargetId, targetId)
                                .eq(GovernanceAppealEntity::getAppealStatus, AppealStatus.PENDING)
                ) > 0;
                if (pendingExists) {
                    throw new AppealStateConflictException("当前目标已有待审核申诉，请等待平台处理结果后再操作");
                }

                GovernanceAppealEntity entity = new GovernanceAppealEntity();
                entity.setTargetType(targetType);
                entity.setTargetId(targetId);
                entity.setMerchantId(merchant.getMerchantId());
                entity.setVenueId(venueId);
                entity.setSubmittedByUserId(currentUser.userId());
                entity.setAppealStatus(AppealStatus.PENDING);
                entity.setReasonSnapshot(reasonSnapshot);
                entity.setAppealContent(appealContent);
                entity.setContactName(contactName);
                entity.setContactPhone(contactPhone);
                entity.setVersion(0L);

                try {
                    appealMapper.insert(entity);
                } catch (DuplicateKeyException duplicateKeyException) {
                    throw new AppealStateConflictException("当前目标已有待审核申诉，请勿重复提交");
                }

                auditService.recordSuccess(
                        currentUser.userId(),
                        ACTION_SUBMIT,
                        TARGET_TYPE_APPEAL,
                        entity.getAppealId().toString(),
                        null,
                        0L,
                        targetType + ":" + targetId
                );
                GovernanceAppealEntity saved = appealMapper.selectById(entity.getAppealId());
                if (saved == null) {
                    throw new AppealServiceUnavailableException("读取申诉记录失败");
                }
                return GovernanceAppealSummary.from(
                        saved,
                        merchant.getBusinessName(),
                        venue == null ? null : venue.getVenueName()
                );
            } catch (DataAccessException exception) {
                log.error("提交治理申诉失败，userId={}，targetType={}，错误类型={}",
                        currentUser.userId(), targetType, exception.getClass().getSimpleName());
                throw new AppealServiceUnavailableException("申诉服务暂不可用");
            }
        });
    }

    /**
     * 商家分页查询本商家的全部申诉历史记录。
     */
    public PageResult<GovernanceAppealSummary> listMyAppeals(
            AuthenticatedUser currentUser,
            int page,
            int pageSize,
            String targetType,
            String status
    ) {
        MerchantEntity merchant = resolveCurrentMerchant(currentUser);
        String normalizedType = normalizeOptionalTargetType(targetType);
        String normalizedStatus = normalizeOptionalStatus(status);

        try {
            LambdaQueryWrapper<GovernanceAppealEntity> query = Wrappers.lambdaQuery(GovernanceAppealEntity.class)
                    .eq(GovernanceAppealEntity::getMerchantId, merchant.getMerchantId())
                    .eq(normalizedType != null, GovernanceAppealEntity::getTargetType, normalizedType)
                    .eq(normalizedStatus != null, GovernanceAppealEntity::getAppealStatus, normalizedStatus)
                    .orderByDesc(GovernanceAppealEntity::getCreatedAt)
                    .orderByDesc(GovernanceAppealEntity::getAppealId);

            Page<GovernanceAppealEntity> result = appealMapper.selectPage(new Page<>(page, pageSize), query);
            return buildSummaryPage(result);
        } catch (DataAccessException exception) {
            log.error("查询商家申诉历史失败，merchantId={}，错误类型={}",
                    merchant.getMerchantId(), exception.getClass().getSimpleName());
            throw new AppealServiceUnavailableException("申诉服务暂不可用");
        }
    }

    /**
     * 平台管理员分页查询全平台治理申诉列表。
     */
    public PageResult<GovernanceAppealSummary> listAdminAppeals(
            int page,
            int pageSize,
            String targetType,
            String status,
            Long merchantId,
            Long venueId
    ) {
        String normalizedType = normalizeOptionalTargetType(targetType);
        String normalizedStatus = normalizeOptionalStatus(status);

        try {
            LambdaQueryWrapper<GovernanceAppealEntity> query = Wrappers.lambdaQuery(GovernanceAppealEntity.class)
                    .eq(normalizedType != null, GovernanceAppealEntity::getTargetType, normalizedType)
                    .eq(normalizedStatus != null, GovernanceAppealEntity::getAppealStatus, normalizedStatus)
                    .eq(merchantId != null, GovernanceAppealEntity::getMerchantId, merchantId)
                    .eq(venueId != null, GovernanceAppealEntity::getVenueId, venueId)
                    .orderByDesc(GovernanceAppealEntity::getCreatedAt)
                    .orderByDesc(GovernanceAppealEntity::getAppealId);

            Page<GovernanceAppealEntity> result = appealMapper.selectPage(new Page<>(page, pageSize), query);
            return buildSummaryPage(result);
        } catch (DataAccessException exception) {
            log.error("管理员查询申诉列表失败，错误类型={}", exception.getClass().getSimpleName());
            throw new AppealServiceUnavailableException("申诉服务暂不可用");
        }
    }

    /**
     * 平台管理员查询单条申诉详情。
     */
    public GovernanceAppealSummary getAdminAppeal(Long appealId) {
        try {
            GovernanceAppealEntity entity = appealMapper.selectById(appealId);
            if (entity == null) {
                throw new AppealNotFoundException("申诉记录不存在");
            }
            return enrichSingle(entity);
        } catch (DataAccessException exception) {
            log.error("查询申诉详情失败，appealId={}，错误类型={}",
                    appealId, exception.getClass().getSimpleName());
            throw new AppealServiceUnavailableException("申诉服务暂不可用");
        }
    }

    /**
     * 平台管理员审核治理申诉：
     * - 通过：先锁定并更新申诉为 APPROVED，再同事务恢复商家为 ACTIVE 或恢复场馆为 OFFLINE；
     * - 驳回：仅更新申诉为 REJECTED，不解除原治理措施，也不覆盖商家/场馆原治理原因。
     */
    @Transactional(rollbackFor = Exception.class)
    public GovernanceAppealSummary reviewAppeal(
            AuthenticatedUser admin,
            Long appealId,
            GovernanceAppealReviewRequest request
    ) {
        String decision = request.decision().trim();
        String reason = request.reason().trim();

        try {
            boolean approve = AppealReviewDecision.APPROVE.equals(decision);
            MerchantEntity lockedMerchant = null;
            VenueEntity lockedVenue = null;

            if (approve) {
                // 统一加锁顺序为 merchant/venue -> governance_appeal，与管理员直接恢复路径保持一致，消除 AB-BA 死锁。
                GovernanceAppealEntity snapshot = appealMapper.selectById(appealId);
                if (snapshot == null) {
                    throw new AppealNotFoundException("申诉记录不存在");
                }
                if (!AppealStatus.PENDING.equals(snapshot.getAppealStatus())) {
                    throw new AppealStateConflictException("该申诉已被处理或自动关闭，请勿重复审核");
                }
                if (AppealTargetType.MERCHANT.equals(snapshot.getTargetType())) {
                    lockedMerchant = merchantMapper.selectByIdForUpdate(snapshot.getMerchantId());
                } else {
                    lockedVenue = venueMapper.selectByIdForUpdate(snapshot.getVenueId());
                }
            }

            GovernanceAppealEntity existing = appealMapper.selectByIdForUpdate(appealId);
            if (existing == null) {
                throw new AppealNotFoundException("申诉记录不存在");
            }
            if (!AppealStatus.PENDING.equals(existing.getAppealStatus())) {
                throw new AppealStateConflictException("该申诉已被处理或自动关闭，请勿重复审核");
            }

            String targetAppealStatus = approve ? AppealStatus.APPROVED : AppealStatus.REJECTED;
            long beforeVersion = existing.getVersion() == null ? 0L : existing.getVersion();
            long afterVersion = beforeVersion + 1;
            LocalDateTime nowUtc = LocalDateTime.now(clock);

            LambdaUpdateWrapper<GovernanceAppealEntity> update = Wrappers.lambdaUpdate(GovernanceAppealEntity.class)
                    .eq(GovernanceAppealEntity::getAppealId, appealId)
                    .eq(GovernanceAppealEntity::getAppealStatus, AppealStatus.PENDING)
                    .eq(GovernanceAppealEntity::getVersion, beforeVersion)
                    .set(GovernanceAppealEntity::getAppealStatus, targetAppealStatus)
                    .set(GovernanceAppealEntity::getReviewedByUserId, admin.userId())
                    .set(GovernanceAppealEntity::getReviewReason, reason)
                    .set(GovernanceAppealEntity::getReviewedAt, nowUtc)
                    .setSql("version = version + 1");
            if (appealMapper.update(null, update) != 1) {
                throw new AppealStateConflictException("申诉状态已被其他操作修改，请刷新后重试");
            }

            if (approve) {
                restoreTargetOnApproval(admin, existing, reason, lockedMerchant, lockedVenue);
            }

            auditService.recordSuccess(
                    admin.userId(),
                    approve ? ACTION_APPROVE : ACTION_REJECT,
                    TARGET_TYPE_APPEAL,
                    appealId.toString(),
                    beforeVersion,
                    afterVersion,
                    reason
            );

            GovernanceAppealEntity updated = appealMapper.selectById(appealId);
            if (updated == null) {
                throw new AppealServiceUnavailableException("读取审核后申诉记录失败");
            }
            return enrichSingle(updated);
        } catch (DataAccessException exception) {
            log.error("审核治理申诉失败，appealId={}，错误类型={}",
                    appealId, exception.getClass().getSimpleName());
            throw new AppealServiceUnavailableException("申诉服务暂不可用");
        }
    }

    /**
     * 平台管理员直接恢复商家为 ACTIVE 时，同步自动关闭待审商家申诉。
     */
    @EventListener
    public void onMerchantRestored(MerchantRestoredEvent event) {
        closePendingAppeals(
                AppealTargetType.MERCHANT,
                event.merchantId(),
                event.operatorUserId(),
                "平台已直接恢复商家主体，待审申诉自动关闭"
        );
    }

    /**
     * 平台管理员直接恢复场馆为 OFFLINE 时，同步自动关闭待审场馆申诉。
     */
    @EventListener
    public void onVenueRestored(VenueRestoredEvent event) {
        closePendingAppeals(
                AppealTargetType.VENUE,
                event.venueId(),
                event.operatorUserId(),
                "平台已直接恢复场馆，待审申诉自动关闭"
        );
    }

    private void restoreTargetOnApproval(
            AuthenticatedUser admin,
            GovernanceAppealEntity appeal,
            String reviewReason,
            MerchantEntity lockedMerchant,
            VenueEntity lockedVenue
    ) {
        String restoreReason = truncate("申诉通过自动恢复：" + reviewReason, 512);
        if (AppealTargetType.MERCHANT.equals(appeal.getTargetType())) {
            MerchantEntity merchant = lockedMerchant != null
                    ? lockedMerchant
                    : merchantMapper.selectByIdForUpdate(appeal.getMerchantId());
            if (merchant == null) {
                throw new AppealNotFoundException("关联商家主体不存在");
            }
            if (MerchantStatus.DISABLED.equals(merchant.getMerchantStatus())) {
                merchantService.updateMerchantStatus(
                        admin,
                        merchant.getMerchantId(),
                        new MerchantStatusUpdateRequest(MerchantStatus.ACTIVE, restoreReason)
                );
            } else if (!MerchantStatus.ACTIVE.equals(merchant.getMerchantStatus())) {
                throw new AppealStateConflictException("当前商家主体状态不允许通过申诉直接恢复");
            }
            return;
        }

        MerchantEntity merchant = merchantMapper.selectById(appeal.getMerchantId());
        if (merchant == null || !MerchantStatus.ACTIVE.equals(merchant.getMerchantStatus())) {
            throw new AppealStateConflictException("所属商家主体当前非启用状态，请先恢复商家主体后再通过场馆申诉");
        }
        VenueEntity venue = lockedVenue != null
                ? lockedVenue
                : venueMapper.selectByIdForUpdate(appeal.getVenueId());
        if (venue == null) {
            throw new AppealNotFoundException("关联场馆不存在");
        }
        if (VenueStatus.FORCED_OFFLINE.equals(venue.getVenueStatus())) {
            venueService.restoreVenue(
                    admin,
                    venue.getVenueId(),
                    new VenueRestoreRequest(restoreReason)
            );
        }
    }

    private void closePendingAppeals(
            String targetType,
            Long targetId,
            Long operatorUserId,
            String closeReason
    ) {
        LocalDateTime nowUtc = LocalDateTime.now(clock);
        LambdaUpdateWrapper<GovernanceAppealEntity> update = Wrappers.lambdaUpdate(GovernanceAppealEntity.class)
                .eq(GovernanceAppealEntity::getTargetType, targetType)
                .eq(GovernanceAppealEntity::getTargetId, targetId)
                .eq(GovernanceAppealEntity::getAppealStatus, AppealStatus.PENDING)
                .set(GovernanceAppealEntity::getAppealStatus, AppealStatus.CLOSED)
                .set(GovernanceAppealEntity::getReviewedByUserId, operatorUserId)
                .set(GovernanceAppealEntity::getReviewReason, closeReason)
                .set(GovernanceAppealEntity::getReviewedAt, nowUtc)
                .setSql("version = version + 1");
        int updatedCount = appealMapper.update(null, update);
        if (updatedCount > 0) {
            auditService.recordSuccess(
                    operatorUserId,
                    ACTION_AUTO_CLOSE,
                    TARGET_TYPE_APPEAL,
                    targetType + ":" + targetId,
                    null,
                    null,
                    closeReason
            );
        }
    }

    private MerchantEntity resolveCurrentMerchant(AuthenticatedUser currentUser) {
        if (!currentUser.hasAnyRole(ROLE_MERCHANT)) {
            throw new AppealForbiddenException("仅认证商家账号可访问申诉功能");
        }
        Optional<Long> merchantId = userMembershipClient.getActiveMerchantId(currentUser.userId());
        return resolveCurrentMerchantInDb(currentUser.userId(), merchantId);
    }

    private MerchantEntity resolveCurrentMerchantInDb(Long userId, Optional<Long> activeMerchantId) {
        try {
            if (activeMerchantId.isPresent()) {
                MerchantEntity entity = merchantMapper.selectById(activeMerchantId.get());
                if (entity != null) {
                    return entity;
                }
            }
            MerchantEntity fallback = merchantMapper.selectOne(
                    Wrappers.lambdaQuery(MerchantEntity.class)
                            .eq(MerchantEntity::getApplicantUserId, userId)
            );
            if (fallback == null) {
                throw new AppealForbiddenException("当前账号未关联商家主体");
            }
            return fallback;
        } catch (DataAccessException exception) {
            log.error("解析当前商家主体失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AppealServiceUnavailableException("申诉服务暂不可用");
        }
    }

    private PageResult<GovernanceAppealSummary> buildSummaryPage(Page<GovernanceAppealEntity> pageResult) {
        List<GovernanceAppealEntity> records = pageResult.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(List.of(), pageResult.getCurrent(), pageResult.getSize(), pageResult.getTotal());
        }

        Set<Long> merchantIds = records.stream()
                .map(GovernanceAppealEntity::getMerchantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> venueIds = records.stream()
                .map(GovernanceAppealEntity::getVenueId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, String> merchantNames = new HashMap<>();
        if (!merchantIds.isEmpty()) {
            merchantMapper.selectBatchIds(merchantIds)
                    .forEach(item -> merchantNames.put(item.getMerchantId(), item.getBusinessName()));
        }

        Map<Long, String> venueNames = new HashMap<>();
        if (!venueIds.isEmpty()) {
            venueMapper.selectBatchIds(venueIds)
                    .forEach(item -> venueNames.put(item.getVenueId(), item.getVenueName()));
        }

        List<GovernanceAppealSummary> items = records.stream()
                .map(entity -> GovernanceAppealSummary.from(
                        entity,
                        merchantNames.get(entity.getMerchantId()),
                        entity.getVenueId() == null ? null : venueNames.get(entity.getVenueId())
                ))
                .toList();
        return new PageResult<>(items, pageResult.getCurrent(), pageResult.getSize(), pageResult.getTotal());
    }

    private GovernanceAppealSummary enrichSingle(GovernanceAppealEntity entity) {
        MerchantEntity merchant = entity.getMerchantId() == null
                ? null
                : merchantMapper.selectById(entity.getMerchantId());
        VenueEntity venue = entity.getVenueId() == null
                ? null
                : venueMapper.selectById(entity.getVenueId());
        return GovernanceAppealSummary.from(
                entity,
                merchant == null ? "" : merchant.getBusinessName(),
                venue == null ? null : venue.getVenueName()
        );
    }

    private String normalizeOptionalTargetType(String targetType) {
        if (targetType == null || targetType.isBlank()) {
            return null;
        }
        String normalized = targetType.trim();
        if (!AppealTargetType.ALL.contains(normalized)) {
            throw new InvalidAppealRequestException("无效的申诉目标类型筛选参数: " + normalized);
        }
        return normalized;
    }

    private String normalizeOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim();
        if (!AppealStatus.ALL.contains(normalized)) {
            throw new InvalidAppealRequestException("无效的申诉状态筛选参数: " + normalized);
        }
        return normalized;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
