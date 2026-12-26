package com.sportsvenue.venue.merchant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.venue.audit.service.VenueAuditService;
import com.sportsvenue.venue.merchant.constant.MerchantReviewDecision;
import com.sportsvenue.venue.merchant.constant.MerchantStatus;
import com.sportsvenue.venue.merchant.dto.MerchantApplication;
import com.sportsvenue.venue.merchant.dto.MerchantApplicationRequest;
import com.sportsvenue.venue.merchant.dto.MerchantRestoredEvent;
import com.sportsvenue.venue.merchant.dto.MerchantReviewRequest;
import com.sportsvenue.venue.merchant.dto.MerchantStatusChangedEvent;
import com.sportsvenue.venue.merchant.dto.MerchantStatusUpdateRequest;
import com.sportsvenue.venue.merchant.entity.MerchantEntity;
import com.sportsvenue.venue.merchant.exception.MerchantNotFoundException;
import com.sportsvenue.venue.merchant.exception.MerchantServiceUnavailableException;
import com.sportsvenue.venue.merchant.exception.MerchantStateConflictException;
import com.sportsvenue.venue.merchant.mapper.MerchantMapper;
import com.sportsvenue.venue.merchant.support.UserMembershipClient;
import com.sportsvenue.common.exception.BusinessException;
import com.sportsvenue.common.response.PageResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 商家入驻申请、平台审核与主体状态管理服务。
 */
@Service
public class MerchantService {

    private static final Logger log =
            LoggerFactory.getLogger(MerchantService.class);

    private static final String TARGET_TYPE_MERCHANT = "MERCHANT";
    private static final String ACTION_REVIEW_APPROVE = "MERCHANT_REVIEW_APPROVE";
    private static final String ACTION_REVIEW_APPROVE_ROLLBACK = "MERCHANT_REVIEW_APPROVE_ROLLBACK";
    private static final String ACTION_REVIEW_REJECT = "MERCHANT_REVIEW_REJECT";
    private static final String ACTION_STATUS_UPDATE = "MERCHANT_STATUS_UPDATE";

    private final MerchantMapper merchantMapper;
    private final UserMembershipClient userMembershipClient;
    private final VenueAuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    public MerchantService(
            MerchantMapper merchantMapper,
            UserMembershipClient userMembershipClient,
            VenueAuditService auditService,
            ApplicationEventPublisher eventPublisher,
            PlatformTransactionManager transactionManager
    ) {
        this.merchantMapper = merchantMapper;
        this.userMembershipClient = userMembershipClient;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 提交或修改重申商家入驻申请：
     * - 无历史申请：创建 PENDING 主体；
     * - 已有 REJECTED 申请：原记录更新资料并重置为 PENDING；
     * - 已有 PENDING / ACTIVE / DISABLED：返回 409。
     */
    @Transactional(rollbackFor = Exception.class)
    public MerchantApplication submitApplication(
            AuthenticatedUser currentUser,
            MerchantApplicationRequest request
    ) {
        if (currentUser.hasAnyRole("PLATFORM_ADMIN")) {
            throw new MerchantStateConflictException("平台管理员账号不支持申请成为商家");
        }
        String businessName = request.businessName().trim();
        String contactName = request.contactName().trim();
        String contactPhone = request.contactPhone().trim();

        try {
            MerchantEntity existing = merchantMapper.selectOne(
                    Wrappers.lambdaQuery(MerchantEntity.class)
                            .eq(MerchantEntity::getApplicantUserId, currentUser.userId())
            );

            final Long merchantId;
            if (existing == null) {
                MerchantEntity entity = new MerchantEntity();
                entity.setApplicantUserId(currentUser.userId());
                entity.setBusinessName(businessName);
                entity.setContactName(contactName);
                entity.setContactPhone(contactPhone);
                entity.setMerchantStatus(MerchantStatus.PENDING);
                entity.setReviewedByUserId(null);
                entity.setReviewReason(null);
                entity.setVersion(0L);
                try {
                    if (merchantMapper.insert(entity) != 1) {
                        throw new MerchantServiceUnavailableException("创建商家申请失败");
                    }
                } catch (DuplicateKeyException duplicateKeyException) {
                    throw new MerchantStateConflictException("当前账号已存在商家申请记录");
                }
                merchantId = entity.getMerchantId();
            } else if (MerchantStatus.REJECTED.equals(existing.getMerchantStatus())) {
                LambdaUpdateWrapper<MerchantEntity> resubmit = Wrappers.lambdaUpdate(MerchantEntity.class)
                        .eq(MerchantEntity::getMerchantId, existing.getMerchantId())
                        .eq(MerchantEntity::getVersion, existing.getVersion())
                        .set(MerchantEntity::getBusinessName, businessName)
                        .set(MerchantEntity::getContactName, contactName)
                        .set(MerchantEntity::getContactPhone, contactPhone)
                        .set(MerchantEntity::getMerchantStatus, MerchantStatus.PENDING)
                        .set(MerchantEntity::getReviewedByUserId, null)
                        .set(MerchantEntity::getReviewReason, null)
                        .setSql("version = version + 1");
                if (merchantMapper.update(null, resubmit) != 1) {
                    throw new MerchantStateConflictException("商家申请状态已变更，请刷新后重试");
                }
                merchantId = existing.getMerchantId();
            } else {
                throw new MerchantStateConflictException(buildExistingConflictMessage(existing.getMerchantStatus()));
            }

            return loadRequiredApplication(merchantId);
        } catch (DataAccessException exception) {
            log.error("提交商家入驻申请失败，userId={}，错误类型={}",
                    currentUser.userId(), exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家申请服务暂不可用");
        }
    }

    /**
     * 查询当前登录用户的商家入驻申请或所属商家主体状态（同时支持申请人与已关联成员账号）。
     */
    public MerchantApplication getMyApplication(AuthenticatedUser currentUser) {
        try {
            MerchantEntity entity = merchantMapper.selectOne(
                    Wrappers.lambdaQuery(MerchantEntity.class)
                            .eq(MerchantEntity::getApplicantUserId, currentUser.userId())
            );
            if (entity == null) {
                Optional<Long> activeMerchantId = userMembershipClient.getActiveMerchantId(currentUser.userId());
                if (activeMerchantId.isPresent()) {
                    entity = merchantMapper.selectById(activeMerchantId.get());
                }
            }
            if (entity == null) {
                throw new MerchantNotFoundException("当前账号尚未提交商家入驻申请");
            }
            return MerchantApplication.from(entity);
        } catch (DataAccessException exception) {
            log.error("查询本人商家申请失败，userId={}，错误类型={}",
                    currentUser.userId(), exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家服务暂不可用");
        }
    }

    /**
     * 平台管理员分页查询商家入驻申请列表。
     */
    public PageResult<MerchantApplication> listApplications(int page, int pageSize, String status) {
        String normalizedStatus = normalizeOptionalStatus(status);
        try {
            LambdaQueryWrapper<MerchantEntity> query = Wrappers.lambdaQuery(MerchantEntity.class)
                    .eq(normalizedStatus != null, MerchantEntity::getMerchantStatus, normalizedStatus)
                    .orderByDesc(MerchantEntity::getCreatedAt);

            Page<MerchantEntity> mpPage = new Page<>(page, pageSize);
            Page<MerchantEntity> result = merchantMapper.selectPage(mpPage, query);

            List<MerchantApplication> items = result.getRecords()
                    .stream()
                    .map(MerchantApplication::from)
                    .toList();

            return new PageResult<>(items, result.getCurrent(), result.getSize(), result.getTotal());
        } catch (DataAccessException exception) {
            log.error("分页查询商家申请列表失败，错误类型={}", exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家服务暂不可用");
        }
    }

    /**
     * 平台管理员审核商家入驻申请：
     * - APPROVE：先通过本地短事务置为 ACTIVE 并记录审计（释放行锁与连接），再在事务外幂等调用 user-service 激活成员与 MERCHANT 角色；
     *   若 user-service 明确 404/409 拒绝（远端未提交），按 afterVersion CAS 回退回 PENDING；
     *   若 user-service 超时/5xx（远端结果未知），保留本地 ACTIVE 防误驳回分裂，支持管理员再次点击通过幂等收敛。
     * - REJECT：短事务置为 REJECTED 并记录审核原因，允许申请人修改重提。
     * 重试相同审核结果按幂等返回；相反结果或非法前置状态返回 409。
     */
    public MerchantApplication reviewApplication(
            AuthenticatedUser admin,
            Long merchantId,
            MerchantReviewRequest request
    ) {
        String decision = request.decision().trim();
        String reason = request.reason().trim();

        if (MerchantReviewDecision.APPROVE.equals(decision)) {
            ApproveCommitOutcome commitOutcome = commitMerchantApprovalInTx(admin, merchantId, reason);
            try {
                userMembershipClient.activateMerchantMembership(
                        commitOutcome.applicantUserId(),
                        merchantId,
                        admin.userId()
                );
            } catch (MerchantStateConflictException | MerchantNotFoundException deterministicRejection) {
                if (!commitOutcome.alreadyActive()) {
                    compensateRevertApprovedToPending(
                            admin.userId(),
                            merchantId,
                            commitOutcome.afterVersion(),
                            deterministicRejection.getMessage()
                    );
                }
                throw deterministicRejection;
            } catch (MerchantServiceUnavailableException unavailable) {
                log.error("商家已提交 ACTIVE 但同步激活 user-service 成员暂未确认（保留 ACTIVE，可重复点击通过幂等收敛），merchantId={}，applicantUserId={}",
                        merchantId, commitOutcome.applicantUserId());
                throw new MerchantServiceUnavailableException("商家审核已生效，但用户商家权限同步暂未确认，请稍后再次点击通过完成同步");
            }
            return loadRequiredApplicationSafely(merchantId);
        }

        return commitMerchantRejectionInTx(admin, merchantId, reason);
    }

    private ApproveCommitOutcome commitMerchantApprovalInTx(
            AuthenticatedUser admin,
            Long merchantId,
            String reason
    ) {
        try {
            ApproveCommitOutcome outcome = transactionTemplate.execute(status -> {
                MerchantEntity entity = merchantMapper.selectByIdForUpdate(merchantId);
                if (entity == null) {
                    throw new MerchantNotFoundException("商家入驻申请不存在");
                }
                if (MerchantStatus.ACTIVE.equals(entity.getMerchantStatus())) {
                    return new ApproveCommitOutcome(entity.getApplicantUserId(), entity.getVersion(), true);
                }
                if (!MerchantStatus.PENDING.equals(entity.getMerchantStatus())) {
                    throw new MerchantStateConflictException("当前商家状态不允许审核通过");
                }

                long beforeVersion = entity.getVersion();
                long afterVersion = beforeVersion + 1;
                updateMerchantReviewState(
                        entity.getMerchantId(),
                        beforeVersion,
                        MerchantStatus.ACTIVE,
                        admin.userId(),
                        reason
                );
                auditService.recordSuccess(
                        admin.userId(),
                        ACTION_REVIEW_APPROVE,
                        TARGET_TYPE_MERCHANT,
                        merchantId.toString(),
                        beforeVersion,
                        afterVersion,
                        reason
                );
                return new ApproveCommitOutcome(entity.getApplicantUserId(), afterVersion, false);
            });
            if (outcome == null) {
                throw new MerchantServiceUnavailableException("商家审核处理异常");
            }
            return outcome;
        } catch (DataAccessException exception) {
            log.error("提交商家审核通过失败，merchantId={}，错误类型={}",
                    merchantId, exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家服务暂不可用");
        }
    }

    private void compensateRevertApprovedToPending(
            Long adminUserId,
            Long merchantId,
            long expectedVersion,
            String rejectionReason
    ) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                LambdaUpdateWrapper<MerchantEntity> revert = Wrappers.lambdaUpdate(MerchantEntity.class)
                        .eq(MerchantEntity::getMerchantId, merchantId)
                        .eq(MerchantEntity::getMerchantStatus, MerchantStatus.ACTIVE)
                        .eq(MerchantEntity::getVersion, expectedVersion)
                        .set(MerchantEntity::getMerchantStatus, MerchantStatus.PENDING)
                        .set(MerchantEntity::getReviewedByUserId, null)
                        .set(MerchantEntity::getReviewReason, null)
                        .setSql("version = version + 1");
                if (merchantMapper.update(null, revert) == 1) {
                    auditService.recordSuccess(
                            adminUserId,
                            ACTION_REVIEW_APPROVE_ROLLBACK,
                            TARGET_TYPE_MERCHANT,
                            merchantId.toString(),
                            expectedVersion,
                            expectedVersion + 1,
                            rejectionReason == null ? "USER_MEMBERSHIP_REJECTED" : rejectionReason
                    );
                }
            });
        } catch (Exception ex) {
            log.error("回退未完成成员激活的商家状态失败，merchantId={}，expectedVersion={}",
                    merchantId, expectedVersion, ex);
        }
    }

    private MerchantApplication commitMerchantRejectionInTx(
            AuthenticatedUser admin,
            Long merchantId,
            String reason
    ) {
        try {
            return transactionTemplate.execute(status -> {
                MerchantEntity entity = merchantMapper.selectByIdForUpdate(merchantId);
                if (entity == null) {
                    throw new MerchantNotFoundException("商家入驻申请不存在");
                }
                if (MerchantStatus.REJECTED.equals(entity.getMerchantStatus())) {
                    return MerchantApplication.from(entity);
                }
                if (!MerchantStatus.PENDING.equals(entity.getMerchantStatus())) {
                    throw new MerchantStateConflictException("当前商家状态不允许驳回");
                }

                long beforeVersion = entity.getVersion();
                long afterVersion = beforeVersion + 1;
                updateMerchantReviewState(
                        entity.getMerchantId(),
                        beforeVersion,
                        MerchantStatus.REJECTED,
                        admin.userId(),
                        reason
                );
                auditService.recordSuccess(
                        admin.userId(),
                        ACTION_REVIEW_REJECT,
                        TARGET_TYPE_MERCHANT,
                        merchantId.toString(),
                        beforeVersion,
                        afterVersion,
                        reason
                );
                return loadRequiredApplication(merchantId);
            });
        } catch (DataAccessException exception) {
            log.error("驳回商家入驻申请失败，merchantId={}，错误类型={}",
                    merchantId, exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家服务暂不可用");
        }
    }

    private MerchantApplication loadRequiredApplicationSafely(Long merchantId) {
        try {
            return loadRequiredApplication(merchantId);
        } catch (DataAccessException exception) {
            log.error("读取已审核商家记录失败，merchantId={}，错误类型={}",
                    merchantId, exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家服务暂不可用");
        }
    }

    /**
     * 平台管理员停用或恢复商家主体（ACTIVE <-> DISABLED）。
     * 停用仅阻止商家经营操作与新预约，不影响关联账号的普通用户（USER）能力。
     */
    @Transactional(rollbackFor = Exception.class)
    public MerchantApplication updateMerchantStatus(
            AuthenticatedUser admin,
            Long merchantId,
            MerchantStatusUpdateRequest request
    ) {
        String targetStatus = request.merchantStatus().trim();
        String reason = request.reason().trim();

        try {
            MerchantEntity entity = merchantMapper.selectByIdForUpdate(merchantId);
            if (entity == null) {
                throw new MerchantNotFoundException("商家主体不存在");
            }

            String currentStatus = entity.getMerchantStatus();
            if (!MerchantStatus.ACTIVE.equals(currentStatus)
                    && !MerchantStatus.DISABLED.equals(currentStatus)) {
                throw new MerchantStateConflictException("仅已通过审核的商家主体支持停用或恢复操作");
            }
            if (Objects.equals(currentStatus, targetStatus)) {
                return MerchantApplication.from(entity);
            }

            long beforeVersion = entity.getVersion();
            long afterVersion = beforeVersion + 1;
            updateMerchantReviewState(
                    entity.getMerchantId(),
                    beforeVersion,
                    targetStatus,
                    admin.userId(),
                    reason
            );
            auditService.recordSuccess(
                    admin.userId(),
                    ACTION_STATUS_UPDATE,
                    TARGET_TYPE_MERCHANT,
                    merchantId.toString(),
                    beforeVersion,
                    afterVersion,
                    reason
            );
            if (!MerchantStatus.ACTIVE.equals(currentStatus) && MerchantStatus.ACTIVE.equals(targetStatus)) {
                eventPublisher.publishEvent(new MerchantRestoredEvent(merchantId, admin.userId(), reason));
            }
            eventPublisher.publishEvent(new MerchantStatusChangedEvent(merchantId));
            return loadRequiredApplication(merchantId);
        } catch (DataAccessException exception) {
            log.error("变更商家主体状态失败，merchantId={}，错误类型={}",
                    merchantId, exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("商家服务暂不可用");
        }
    }

    private void updateMerchantReviewState(
            Long merchantId,
            long expectedVersion,
            String targetStatus,
            Long reviewerUserId,
            String reason
    ) {
        LambdaUpdateWrapper<MerchantEntity> update = Wrappers.lambdaUpdate(MerchantEntity.class)
                .eq(MerchantEntity::getMerchantId, merchantId)
                .eq(MerchantEntity::getVersion, expectedVersion)
                .set(MerchantEntity::getMerchantStatus, targetStatus)
                .set(MerchantEntity::getReviewedByUserId, reviewerUserId)
                .set(MerchantEntity::getReviewReason, reason)
                .setSql("version = version + 1");
        if (merchantMapper.update(null, update) != 1) {
            throw new MerchantStateConflictException("商家状态已被其他操作修改，请刷新后重试");
        }
    }

    private MerchantApplication loadRequiredApplication(Long merchantId) {
        MerchantEntity entity = merchantMapper.selectById(merchantId);
        if (entity == null) {
            throw new MerchantServiceUnavailableException("读取商家记录失败");
        }
        return MerchantApplication.from(entity);
    }

    private String normalizeOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim();
        if (!MerchantStatus.ALL.contains(normalized)) {
            throw new InvalidMerchantQueryException("无效的商家状态筛选参数: " + normalized);
        }
        return normalized;
    }

    private String buildExistingConflictMessage(String currentStatus) {
        return switch (currentStatus) {
            case MerchantStatus.PENDING -> "您已提交商家入驻申请，正在等待平台审核";
            case MerchantStatus.ACTIVE -> "您的账号已是认证商家，无需重复申请";
            case MerchantStatus.DISABLED -> "关联商家主体已被停用，请联系平台管理员处理";
            default -> "当前商家状态不允许重复申请";
        };
    }

    private record ApproveCommitOutcome(
            Long applicantUserId,
            long afterVersion,
            boolean alreadyActive
    ) {
    }

    private static final class InvalidMerchantQueryException extends BusinessException {

        private InvalidMerchantQueryException(String message) {
            super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
        }
    }
}
