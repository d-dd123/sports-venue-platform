package com.sportsvenue.user.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.dto.UserProfile;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.exception.PhoneAlreadyRegisteredException;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.account.support.DefaultNicknameGenerator;
import com.sportsvenue.user.auth.dto.AuthResult;
import com.sportsvenue.user.auth.dto.RegisterRequest;
import com.sportsvenue.user.auth.exception.UserRoleUnavailableException;
import com.sportsvenue.user.role.constant.RoleCode;
import com.sportsvenue.user.role.constant.RoleStatus;
import com.sportsvenue.user.role.entity.RoleEntity;
import com.sportsvenue.user.role.entity.UserRoleEntity;
import com.sportsvenue.user.role.mapper.RoleMapper;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import com.sportsvenue.user.security.password.PasswordHasher;
import com.sportsvenue.user.security.session.CreatedRefreshSession;
import com.sportsvenue.user.security.session.RefreshSessionService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * 用户注册编排服务：创建账号、授予 USER 角色并签发首个登录会话。
 */
@Service
public class RegistrationService {

    private static final String PHONE_UNIQUE_KEY = "uk_user_account_phone";

    private final RoleMapper roleMapper;
    private final UserAccountMapper userAccountMapper;
    private final UserRoleMapper userRoleMapper;
    private final PasswordHasher passwordHasher;
    private final DefaultNicknameGenerator nicknameGenerator;
    private final RefreshSessionService refreshSessionService;

    public RegistrationService(
            RoleMapper roleMapper,
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper,
            PasswordHasher passwordHasher,
            DefaultNicknameGenerator nicknameGenerator,
            RefreshSessionService refreshSessionService
    ) {
        this.roleMapper = roleMapper;
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordHasher = passwordHasher;
        this.nicknameGenerator = nicknameGenerator;
        this.refreshSessionService = refreshSessionService;
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthResult register(RegisterRequest request) {
        LambdaQueryWrapper<RoleEntity> roleQuery =
                Wrappers.lambdaQuery(RoleEntity.class)
                        .eq(RoleEntity::getRoleCode, RoleCode.USER)
                        .eq(RoleEntity::getRoleStatus, RoleStatus.ACTIVE);

        RoleEntity userRole = roleMapper.selectOne(roleQuery);
        if (userRole == null) {
            throw new UserRoleUnavailableException();
        }

        String nickname = request.getNickname() == null
                ? nicknameGenerator.generate()
                : request.getNickname();

        UserAccountEntity account = new UserAccountEntity();
        account.setPhone(request.getPhone());
        account.setPasswordHash(passwordHasher.hash(request.getPassword()));
        account.setNickname(nickname);
        account.setAccountStatus(AccountStatus.ACTIVE);
        account.setTokenVersion(0L);
        account.setCreatedByUserId(null);
        account.setUpdatedByUserId(null);
        account.setVersion(0L);

        try {
            int inserted = userAccountMapper.insert(account);
            if (inserted != 1) {
                throw new IllegalStateException("用户账号未能创建");
            }
        } catch (DuplicateKeyException exception) {
            if (isPhoneUniqueConflict(exception)) {
                throw new PhoneAlreadyRegisteredException();
            }
            throw exception;
        }

        UserRoleEntity assignment = new UserRoleEntity();
        assignment.setUserId(account.getUserId());
        assignment.setRoleId(userRole.getRoleId());
        assignment.setGrantedByUserId(null);
        assignment.setRevokedAt(null);
        assignment.setAssignmentStatus(RoleStatus.ASSIGNMENT_ACTIVE);

        int assigned = userRoleMapper.insert(assignment);
        if (assigned != 1) {
            throw new IllegalStateException("用户角色分配未能创建");
        }

        List<String> roles = List.of(RoleCode.USER);

        CreatedRefreshSession createdSession = refreshSessionService.create(
                account.getUserId(),
                account.getTokenVersion(),
                roles
        );

        // 数据库事务未提交时，补偿删除已写入 Redis 的刷新会话
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            refreshSessionService.removeCreatedSession(createdSession);
                        }
                    }
                }
        );

        return new AuthResult(
                UserProfile.from(account, roles),
                createdSession.tokenPair()
        );
    }

    private boolean isPhoneUniqueConflict(DuplicateKeyException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause.getMessage() != null
                    && cause.getMessage().contains(PHONE_UNIQUE_KEY)) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}
