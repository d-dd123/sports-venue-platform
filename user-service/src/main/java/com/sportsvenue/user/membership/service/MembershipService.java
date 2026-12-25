package com.sportsvenue.user.membership.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.membership.constant.MembershipStatus;
import com.sportsvenue.user.membership.dto.ActivateMerchantMembershipRequest;
import com.sportsvenue.user.membership.dto.MerchantMembership;
import com.sportsvenue.user.membership.entity.MerchantMembershipEntity;
import com.sportsvenue.user.membership.exception.MembershipStateUnavailableException;
import com.sportsvenue.user.membership.exception.MerchantMembershipConflictException;
import com.sportsvenue.user.membership.exception.MerchantMembershipNotFoundException;
import com.sportsvenue.user.membership.mapper.MerchantMembershipMapper;
import com.sportsvenue.user.role.constant.RoleCode;
import com.sportsvenue.user.role.service.RoleService;
import com.sportsvenue.user.security.authz.AuthorizationSnapshotCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * 商家成员关系内部服务：维护 user_id 与 merchant_id 的归属关系及 MERCHANT 角色授予。
 */
@Service
public class MembershipService {

    private static final Logger log =
            LoggerFactory.getLogger(MembershipService.class);

    private final MerchantMembershipMapper membershipMapper;
    private final UserAccountMapper userAccountMapper;
    private final RoleService roleService;
    private final AuthorizationSnapshotCacheService authorizationSnapshotCacheService;

    public MembershipService(
            MerchantMembershipMapper membershipMapper,
            UserAccountMapper userAccountMapper,
            RoleService roleService,
            AuthorizationSnapshotCacheService authorizationSnapshotCacheService
    ) {
        this.membershipMapper = membershipMapper;
        this.userAccountMapper = userAccountMapper;
        this.roleService = roleService;
        this.authorizationSnapshotCacheService = authorizationSnapshotCacheService;
    }

    /**
     * 查询指定用户当前生效的商家成员关系；账号不存在或尚无有效商家归属均返回 404。
     */
    public MerchantMembership getUserMerchantMembership(Long userId) {
        try {
            UserAccountEntity account = userAccountMapper.selectById(userId);
            if (account == null) {
                throw new MerchantMembershipNotFoundException("USER_NOT_FOUND", "用户账号不存在");
            }
            MerchantMembershipEntity entity = membershipMapper.selectOne(
                    Wrappers.lambdaQuery(MerchantMembershipEntity.class)
                            .eq(MerchantMembershipEntity::getUserId, userId)
                            .eq(MerchantMembershipEntity::getStatus, MembershipStatus.ACTIVE)
            );
            if (entity == null) {
                throw new MerchantMembershipNotFoundException("MEMBERSHIP_NOT_FOUND", "该用户暂无生效的商家成员关系");
            }
            return MerchantMembership.from(entity);
        } catch (DataAccessException exception) {
            log.error("查询用户商家成员关系失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new MembershipStateUnavailableException();
        }
    }

    /**
     * 商家入驻审核通过后同步调用的内部接口：
     * 在单事务内写入 ACTIVE 成员关系、授予 MERCHANT 全局角色并递增 token_version（要求用户重新登录刷新身份）。
     * 基于 {@code uk_membership_user} 唯一约束与状态判断天然幂等：同用户同商家重复激活直接返回原结果，跨商家绑定返回 409。
     */
    @Transactional(rollbackFor = Exception.class)
    public MerchantMembership activateMerchantMembership(ActivateMerchantMembershipRequest request) {
        Long userId = Long.parseLong(request.userId());
        Long merchantId = Long.parseLong(request.merchantId());
        Long operatorUserId = Long.parseLong(request.operatorUserId());

        final MerchantMembershipEntity saved;
        try {
            UserAccountEntity account = userAccountMapper.selectById(userId);
            if (account == null) {
                throw new MerchantMembershipNotFoundException("USER_NOT_FOUND", "用户账号不存在");
            }
            if (!AccountStatus.ACTIVE.equals(account.getAccountStatus())) {
                throw new MerchantMembershipConflictException("目标用户账号未处于 ACTIVE 状态，无法开通商家权限");
            }

            MerchantMembershipEntity existing = membershipMapper.selectOne(
                    Wrappers.lambdaQuery(MerchantMembershipEntity.class)
                            .eq(MerchantMembershipEntity::getUserId, userId)
            );

            boolean roleNewlyAssigned;
            boolean membershipChanged = false;
            Long membershipId;

            if (existing == null) {
                MerchantMembershipEntity entity = new MerchantMembershipEntity();
                entity.setUserId(userId);
                entity.setMerchantId(merchantId);
                entity.setStatus(MembershipStatus.ACTIVE);
                entity.setGrantedByUserId(operatorUserId);
                entity.setVersion(0L);
                try {
                    if (membershipMapper.insert(entity) != 1) {
                        throw new MembershipStateUnavailableException();
                    }
                } catch (DuplicateKeyException duplicateKeyException) {
                    throw new MerchantMembershipConflictException("该用户已绑定其他商家成员关系");
                }
                membershipId = entity.getMembershipId();
                membershipChanged = true;
            } else {
                if (!Objects.equals(existing.getMerchantId(), merchantId)) {
                    throw new MerchantMembershipConflictException("该用户已归属其他商家，不能重复绑定");
                }
                membershipId = existing.getMembershipId();
                if (!MembershipStatus.ACTIVE.equals(existing.getStatus())) {
                    LambdaUpdateWrapper<MerchantMembershipEntity> reactivate =
                            Wrappers.lambdaUpdate(MerchantMembershipEntity.class)
                                    .eq(MerchantMembershipEntity::getMembershipId, membershipId)
                                    .set(MerchantMembershipEntity::getStatus, MembershipStatus.ACTIVE)
                                    .set(MerchantMembershipEntity::getGrantedByUserId, operatorUserId)
                                    .setSql("version = version + 1");
                    if (membershipMapper.update(null, reactivate) != 1) {
                        throw new MembershipStateUnavailableException();
                    }
                    membershipChanged = true;
                }
            }

            roleNewlyAssigned = roleService.ensureActiveRoleAssigned(
                    userId,
                    RoleCode.MERCHANT,
                    operatorUserId
            );

            if (membershipChanged || roleNewlyAssigned) {
                incrementTokenVersion(userId, operatorUserId);
                authorizationSnapshotCacheService.evictAfterCommit(userId);
            }

            saved = membershipMapper.selectById(membershipId);
            if (saved == null) {
                throw new MembershipStateUnavailableException();
            }
        } catch (DataAccessException exception) {
            log.error("激活商家成员关系失败，userId={}，merchantId={}，错误类型={}",
                    userId, merchantId, exception.getClass().getSimpleName());
            throw new MembershipStateUnavailableException();
        }

        return MerchantMembership.from(saved);
    }

    private void incrementTokenVersion(Long userId, Long operatorUserId) {
        LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                .eq(UserAccountEntity::getUserId, userId)
                .set(UserAccountEntity::getUpdatedByUserId, operatorUserId)
                .setSql("token_version = token_version + 1, version = version + 1");
        if (userAccountMapper.update(null, update) != 1) {
            throw new MembershipStateUnavailableException();
        }
    }
}
