package com.sportsvenue.user.admin.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.dto.NicknameUpdateRequest;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.admin.dto.AccountStatusUpdateRequest;
import com.sportsvenue.user.admin.dto.PlatformAdminRoleUpdateRequest;
import com.sportsvenue.user.admin.dto.UserAdmin;
import com.sportsvenue.user.admin.exception.AdminUserConflictException;
import com.sportsvenue.user.admin.exception.AdminUserInvalidRequestException;
import com.sportsvenue.user.admin.exception.AdminUserNotFoundException;
import com.sportsvenue.user.admin.exception.AdminUserServiceUnavailableException;
import com.sportsvenue.user.audit.service.AdminAuditService;
import com.sportsvenue.user.role.constant.RoleCode;
import com.sportsvenue.user.role.constant.RoleStatus;
import com.sportsvenue.user.role.dto.UserRoleCodeRow;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import com.sportsvenue.user.role.service.RoleService;
import com.sportsvenue.user.security.authz.AuthorizationSnapshotCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 平台管理员用户治理服务：用户检索、账号启停、昵称修改与平台管理员角色授权/撤销。
 */
@Service
public class AdminUserService {

    private static final Logger log = LoggerFactory.getLogger(AdminUserService.class);
    private static final Pattern PHONE_QUERY_PATTERN = Pattern.compile("^[0-9]{1,11}$");

    private static final String TARGET_TYPE_USER = "USER";
    private static final String ACTION_STATUS_UPDATE = "USER_STATUS_UPDATE";
    private static final String ACTION_NICKNAME_UPDATE = "USER_NICKNAME_UPDATE";
    private static final String ACTION_ROLE_GRANT = "PLATFORM_ADMIN_GRANT";
    private static final String ACTION_ROLE_REVOKE = "PLATFORM_ADMIN_REVOKE";
    private static final String NICKNAME_AUDIT_REASON = "平台管理员修改用户昵称";

    private final UserAccountMapper userAccountMapper;
    private final UserRoleMapper userRoleMapper;
    private final RoleService roleService;
    private final AdminAuditService adminAuditService;
    private final AuthorizationSnapshotCacheService authorizationSnapshotCacheService;

    public AdminUserService(
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper,
            RoleService roleService,
            AdminAuditService adminAuditService,
            AuthorizationSnapshotCacheService authorizationSnapshotCacheService
    ) {
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleService = roleService;
        this.adminAuditService = adminAuditService;
        this.authorizationSnapshotCacheService = authorizationSnapshotCacheService;
    }

    /**
     * 平台管理员分页查询用户列表。
     */
    public PageResult<UserAdmin> listUsers(
            int page,
            int pageSize,
            String phone,
            String nickname,
            String accountStatus
    ) {
        String normalizedPhone = normalizeOptionalPhoneFilter(phone);
        String phonePattern = toPrefixLikePattern(normalizedPhone);
        String nicknamePattern = toContainsLikePattern(nickname);
        String normalizedStatus = normalizeOptionalStatusFilter(accountStatus);

        try {
            Page<UserAccountEntity> mpPage = new Page<>(page, pageSize);
            Page<UserAccountEntity> result = userAccountMapper.selectAdminUsersPage(
                    mpPage,
                    phonePattern,
                    nicknamePattern,
                    normalizedStatus
            );
            return toUserAdminPage(result);
        } catch (DataAccessException exception) {
            log.error("平台查询用户列表失败，错误类型={}", exception.getClass().getSimpleName());
            throw new AdminUserServiceUnavailableException();
        }
    }

    /**
     * 启用或停用指定用户账号；状态实际变化时递增 token_version 并同事务记录审计。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAdmin updateUserStatus(
            AuthenticatedUser operator,
            Long targetUserId,
            AccountStatusUpdateRequest request
    ) {
        String targetStatus = normalizeRequiredStatus(request.accountStatus());
        String reason = normalizeRequiredReason(request.reason());

        if (AccountStatus.DISABLED.equals(targetStatus) && Objects.equals(operator.userId(), targetUserId)) {
            throw new AdminUserConflictException("不能停用当前登录的管理员账号");
        }

        try {
            if (AccountStatus.DISABLED.equals(targetStatus)) {
                // 必须在事务内任何普通 SELECT 之前先锁 PLATFORM_ADMIN 角色行，
                // 避免 InnoDB RR 提前固定 ReadView 导致双管理员并发互停绕过最后管理员保护。
                roleService.lockActiveRole(RoleCode.PLATFORM_ADMIN);
            }

            UserAccountEntity target = loadRequiredAccount(targetUserId);
            List<String> roles = userRoleMapper.findActiveRoleCodesByUserId(targetUserId);

            if (AccountStatus.DISABLED.equals(targetStatus)
                    && roles.contains(RoleCode.PLATFORM_ADMIN)
                    && userRoleMapper.countOtherActiveAccountUsersWithActiveRole(
                    RoleCode.PLATFORM_ADMIN, targetUserId) == 0) {
                throw new AdminUserConflictException("系统必须至少保留一名有效的平台管理员");
            }

            if (Objects.equals(target.getAccountStatus(), targetStatus)) {
                adminAuditService.recordSuccess(
                        operator.userId(),
                        ACTION_STATUS_UPDATE,
                        TARGET_TYPE_USER,
                        targetUserId.toString(),
                        reason
                );
                return UserAdmin.from(target, roles);
            }

            LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                    .eq(UserAccountEntity::getUserId, targetUserId)
                    .eq(UserAccountEntity::getVersion, target.getVersion())
                    .set(UserAccountEntity::getAccountStatus, targetStatus)
                    .set(UserAccountEntity::getUpdatedByUserId, operator.userId())
                    .setSql("token_version = token_version + 1, version = version + 1");

            if (userAccountMapper.update(null, update) != 1) {
                throw new AdminUserConflictException("目标账号状态已被其他操作修改，请刷新后重试");
            }
            authorizationSnapshotCacheService.evictAfterCommit(targetUserId);

            adminAuditService.recordSuccess(
                    operator.userId(),
                    ACTION_STATUS_UPDATE,
                    TARGET_TYPE_USER,
                    targetUserId.toString(),
                    reason
            );

            UserAccountEntity refreshed = loadRequiredAccount(targetUserId);
            return UserAdmin.from(refreshed, roles);
        } catch (DataAccessException exception) {
            log.error("平台变更用户状态失败，targetUserId={}，错误类型={}",
                    targetUserId, exception.getClass().getSimpleName());
            throw new AdminUserServiceUnavailableException();
        }
    }

    /**
     * 平台管理员修改指定用户昵称（不改变密码、手机号、角色或 token_version）。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAdmin updateUserProfileAsAdmin(
            AuthenticatedUser operator,
            Long targetUserId,
            NicknameUpdateRequest request
    ) {
        String newNickname = request.getNickname();

        try {
            UserAccountEntity target = loadRequiredAccount(targetUserId);
            if (!Objects.equals(target.getNickname(), newNickname)) {
                LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                        .eq(UserAccountEntity::getUserId, targetUserId)
                        .eq(UserAccountEntity::getVersion, target.getVersion())
                        .set(UserAccountEntity::getNickname, newNickname)
                        .set(UserAccountEntity::getUpdatedByUserId, operator.userId())
                        .setSql("version = version + 1");
                if (userAccountMapper.update(null, update) != 1) {
                    throw new AdminUserConflictException("目标账号资料已被其他操作修改，请刷新后重试");
                }
            }

            adminAuditService.recordSuccess(
                    operator.userId(),
                    ACTION_NICKNAME_UPDATE,
                    TARGET_TYPE_USER,
                    targetUserId.toString(),
                    NICKNAME_AUDIT_REASON
            );

            UserAccountEntity refreshed = loadRequiredAccount(targetUserId);
            List<String> roles = userRoleMapper.findActiveRoleCodesByUserId(targetUserId);
            return UserAdmin.from(refreshed, roles);
        } catch (DataAccessException exception) {
            log.error("平台修改用户昵称失败，targetUserId={}，错误类型={}",
                    targetUserId, exception.getClass().getSimpleName());
            throw new AdminUserServiceUnavailableException();
        }
    }

    /**
     * 授予或撤销指定账号的 PLATFORM_ADMIN 全局角色（禁止修改本人、仅操作 ACTIVE 账号、保留至少一名有效管理员）。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAdmin setPlatformAdminRole(
            AuthenticatedUser operator,
            Long targetUserId,
            PlatformAdminRoleUpdateRequest request
    ) {
        String assignmentStatus = normalizeRequiredAssignmentStatus(request.assignmentStatus());
        String reason = normalizeRequiredReason(request.reason());

        if (Objects.equals(operator.userId(), targetUserId)) {
            throw new AdminUserConflictException("不能修改自己的平台管理员角色");
        }

        try {
            // 先锁 PLATFORM_ADMIN 角色行，再读取账号与角色状态，确保在 InnoDB RR 下读取已提交最新视图。
            roleService.lockActiveRole(RoleCode.PLATFORM_ADMIN);

            UserAccountEntity target = loadRequiredAccount(targetUserId);
            if (!AccountStatus.ACTIVE.equals(target.getAccountStatus())) {
                throw new AdminUserConflictException("仅支持管理处于启用状态的账号");
            }

            final boolean changed;
            final String action;
            if (RoleStatus.ASSIGNMENT_ACTIVE.equals(assignmentStatus)) {
                changed = roleService.ensureActiveRoleAssigned(
                        targetUserId,
                        RoleCode.PLATFORM_ADMIN,
                        operator.userId()
                );
                action = ACTION_ROLE_GRANT;
            } else {
                List<String> currentRoles = userRoleMapper.findActiveRoleCodesByUserId(targetUserId);
                if (currentRoles.contains(RoleCode.PLATFORM_ADMIN)
                        && userRoleMapper.countOtherActiveAccountUsersWithActiveRole(
                        RoleCode.PLATFORM_ADMIN, targetUserId) == 0) {
                    throw new AdminUserConflictException("系统必须至少保留一名有效的平台管理员");
                }
                changed = roleService.revokeActiveRole(targetUserId, RoleCode.PLATFORM_ADMIN);
                action = ACTION_ROLE_REVOKE;
            }

            if (changed) {
                LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                        .eq(UserAccountEntity::getUserId, targetUserId)
                        .eq(UserAccountEntity::getVersion, target.getVersion())
                        .set(UserAccountEntity::getUpdatedByUserId, operator.userId())
                        .setSql("token_version = token_version + 1, version = version + 1");
                if (userAccountMapper.update(null, update) != 1) {
                    throw new AdminUserConflictException("目标账号授权状态已被其他操作修改，请刷新后重试");
                }
                authorizationSnapshotCacheService.evictAfterCommit(targetUserId);
            }

            adminAuditService.recordSuccess(
                    operator.userId(),
                    action,
                    TARGET_TYPE_USER,
                    targetUserId.toString(),
                    reason
            );

            UserAccountEntity refreshed = loadRequiredAccount(targetUserId);
            List<String> roles = userRoleMapper.findActiveRoleCodesByUserId(targetUserId);
            return UserAdmin.from(refreshed, roles);
        } catch (DataAccessException exception) {
            log.error("平台变更管理员角色失败，targetUserId={}，错误类型={}",
                    targetUserId, exception.getClass().getSimpleName());
            throw new AdminUserServiceUnavailableException();
        }
    }

    private UserAccountEntity loadRequiredAccount(Long targetUserId) {
        UserAccountEntity entity = userAccountMapper.selectById(targetUserId);
        if (entity == null) {
            throw new AdminUserNotFoundException("用户账号不存在");
        }
        return entity;
    }

    private PageResult<UserAdmin> toUserAdminPage(Page<UserAccountEntity> pageResult) {
        List<UserAccountEntity> records = pageResult.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(List.of(), pageResult.getCurrent(), pageResult.getSize(), pageResult.getTotal());
        }

        List<Long> userIds = records.stream().map(UserAccountEntity::getUserId).toList();
        Map<Long, List<String>> roleMap = loadRolesMap(userIds);
        List<UserAdmin> items = records.stream()
                .map(account -> UserAdmin.from(account, roleMap.getOrDefault(account.getUserId(), List.of())))
                .toList();
        return new PageResult<>(items, pageResult.getCurrent(), pageResult.getSize(), pageResult.getTotal());
    }

    private Map<Long, List<String>> loadRolesMap(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<UserRoleCodeRow> rows = userRoleMapper.findActiveRoleCodesByUserIds(userIds);
        Map<Long, List<String>> grouped = new HashMap<>();
        for (UserRoleCodeRow row : rows) {
            grouped.computeIfAbsent(row.userId(), key -> new ArrayList<>()).add(row.roleCode());
        }
        return grouped;
    }

    private String normalizeOptionalPhoneFilter(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String trimmed = rawPhone.trim();
        if (!PHONE_QUERY_PATTERN.matcher(trimmed).matches()) {
            throw new AdminUserInvalidRequestException("手机号筛选仅支持 1 至 11 位数字");
        }
        return trimmed;
    }

    private String normalizeOptionalStatusFilter(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return null;
        }
        String trimmed = rawStatus.trim();
        if (!AccountStatus.ALL.contains(trimmed)) {
            throw new AdminUserInvalidRequestException("无效的账号状态筛选参数: " + trimmed);
        }
        return trimmed;
    }

    private String normalizeRequiredStatus(String rawStatus) {
        String trimmed = rawStatus == null ? "" : rawStatus.trim();
        if (!AccountStatus.ALL.contains(trimmed)) {
            throw new AdminUserInvalidRequestException("不支持的目标账号状态: " + trimmed);
        }
        return trimmed;
    }

    private String normalizeRequiredAssignmentStatus(String rawStatus) {
        String trimmed = rawStatus == null ? "" : rawStatus.trim();
        if (!RoleStatus.ASSIGNMENT_ALL.contains(trimmed)) {
            throw new AdminUserInvalidRequestException("不支持的角色分配状态: " + trimmed);
        }
        return trimmed;
    }

    private String normalizeRequiredReason(String rawReason) {
        String trimmed = rawReason == null ? "" : rawReason.trim();
        if (trimmed.isEmpty()) {
            throw new AdminUserInvalidRequestException("操作说明不能为空");
        }
        return trimmed;
    }

    private String toPrefixLikePattern(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String escaped = raw.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return escaped + "%";
    }

    private String toContainsLikePattern(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String escaped = raw.trim()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escaped + "%";
    }
}
