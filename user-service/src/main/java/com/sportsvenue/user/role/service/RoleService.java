package com.sportsvenue.user.role.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.role.constant.RoleStatus;
import com.sportsvenue.user.role.entity.RoleEntity;
import com.sportsvenue.user.role.entity.UserRoleEntity;
import com.sportsvenue.user.role.exception.RoleUnavailableException;
import com.sportsvenue.user.role.mapper.RoleMapper;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 全局角色分配服务：供注册、商家入驻激活与管理员初始化等场景复用。
 */
@Service
public class RoleService {

    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final Clock clock;

    public RoleService(
            RoleMapper roleMapper,
            UserRoleMapper userRoleMapper,
            Clock applicationClock
    ) {
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.clock = applicationClock;
    }

    /**
     * 确保目标用户拥有指定的生效全局角色；若先前不存在或已被撤销则写入/恢复为 ACTIVE。
     *
     * @return {@code true} 表示本次实际新增或重新激活了角色分配；{@code false} 表示该用户原本已生效拥有该角色
     */
    public boolean ensureActiveRoleAssigned(Long userId, String roleCode, Long grantedByUserId) {
        RoleEntity role = roleMapper.selectOne(
                Wrappers.lambdaQuery(RoleEntity.class)
                        .eq(RoleEntity::getRoleCode, roleCode)
                        .eq(RoleEntity::getRoleStatus, RoleStatus.ACTIVE)
        );
        if (role == null) {
            throw new RoleUnavailableException();
        }

        UserRoleEntity existing = userRoleMapper.selectOne(
                Wrappers.lambdaQuery(UserRoleEntity.class)
                        .eq(UserRoleEntity::getUserId, userId)
                        .eq(UserRoleEntity::getRoleId, role.getRoleId())
        );

        LocalDateTime nowUtc = LocalDateTime.now(clock);
        if (existing == null) {
            UserRoleEntity assignment = new UserRoleEntity();
            assignment.setUserId(userId);
            assignment.setRoleId(role.getRoleId());
            assignment.setGrantedByUserId(grantedByUserId);
            assignment.setGrantedAt(nowUtc);
            assignment.setRevokedAt(null);
            assignment.setAssignmentStatus(RoleStatus.ASSIGNMENT_ACTIVE);
            if (userRoleMapper.insert(assignment) != 1) {
                throw new IllegalStateException("用户角色分配写入失败");
            }
            return true;
        }

        if (RoleStatus.ASSIGNMENT_ACTIVE.equals(existing.getAssignmentStatus())) {
            return false;
        }

        LambdaUpdateWrapper<UserRoleEntity> reactivate = Wrappers.lambdaUpdate(UserRoleEntity.class)
                .eq(UserRoleEntity::getUserId, userId)
                .eq(UserRoleEntity::getRoleId, role.getRoleId())
                .set(UserRoleEntity::getAssignmentStatus, RoleStatus.ASSIGNMENT_ACTIVE)
                .set(UserRoleEntity::getRevokedAt, null)
                .set(UserRoleEntity::getGrantedByUserId, grantedByUserId)
                .set(UserRoleEntity::getGrantedAt, nowUtc);
        if (userRoleMapper.update(null, reactivate) != 1) {
            throw new IllegalStateException("用户角色分配恢复失败");
        }
        return true;
    }

    /**
     * 加行锁读取指定生效全局角色记录，供平台管理员授权/撤销并发保护使用。
     */
    public RoleEntity lockActiveRole(String roleCode) {
        RoleEntity role = roleMapper.selectActiveRoleForUpdate(roleCode);
        if (role == null) {
            throw new RoleUnavailableException();
        }
        return role;
    }

    /**
     * 撤销指定用户的全局角色分配。
     *
     * @return {@code true} 表示本次实际将 ACTIVE 角色撤销为 REVOKED；{@code false} 表示该用户原本未生效持有该角色
     */
    public boolean revokeActiveRole(Long userId, String roleCode) {
        RoleEntity role = roleMapper.selectOne(
                Wrappers.lambdaQuery(RoleEntity.class)
                        .eq(RoleEntity::getRoleCode, roleCode)
                        .eq(RoleEntity::getRoleStatus, RoleStatus.ACTIVE)
        );
        if (role == null) {
            throw new RoleUnavailableException();
        }

        UserRoleEntity existing = userRoleMapper.selectOne(
                Wrappers.lambdaQuery(UserRoleEntity.class)
                        .eq(UserRoleEntity::getUserId, userId)
                        .eq(UserRoleEntity::getRoleId, role.getRoleId())
        );
        if (existing == null || !RoleStatus.ASSIGNMENT_ACTIVE.equals(existing.getAssignmentStatus())) {
            return false;
        }

        LocalDateTime nowUtc = LocalDateTime.now(clock);
        LambdaUpdateWrapper<UserRoleEntity> revoke = Wrappers.lambdaUpdate(UserRoleEntity.class)
                .eq(UserRoleEntity::getUserId, userId)
                .eq(UserRoleEntity::getRoleId, role.getRoleId())
                .eq(UserRoleEntity::getAssignmentStatus, RoleStatus.ASSIGNMENT_ACTIVE)
                .set(UserRoleEntity::getAssignmentStatus, RoleStatus.ASSIGNMENT_REVOKED)
                .set(UserRoleEntity::getRevokedAt, nowUtc);
        if (userRoleMapper.update(null, revoke) != 1) {
            throw new IllegalStateException("用户角色分配撤销失败");
        }
        return true;
    }
}
