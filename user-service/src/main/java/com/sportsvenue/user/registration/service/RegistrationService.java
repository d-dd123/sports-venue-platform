package com.sportsvenue.user.registration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.auth.session.CreatedRefreshSession;
import com.sportsvenue.user.auth.session.service.RefreshSessionService;
import com.sportsvenue.user.mapper.RoleMapper;
import com.sportsvenue.user.mapper.UserAccountMapper;
import com.sportsvenue.user.mapper.UserRoleMapper;
import com.sportsvenue.user.registration.dto.RegisterRequest;
import com.sportsvenue.user.registration.dto.RegisteredUser;
import com.sportsvenue.user.registration.dto.RegistrationAuthResult;
import com.sportsvenue.user.registration.exception.PhoneAlreadyRegisteredException;
import com.sportsvenue.user.registration.exception.UserRoleUnavailableException;
import com.sportsvenue.user.registration.support.DefaultNicknameGenerator;
import com.sportsvenue.user.registration.support.PasswordHasher;
import com.sportsvenue.user.role.entity.RoleEntity;
import com.sportsvenue.user.role.entity.UserRoleEntity;
import com.sportsvenue.user.user.entity.UserAccountEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Service
public class RegistrationService {

    private static final String USER_ROLE_CODE = "USER";
    private static final String ACTIVE_STATUS = "ACTIVE";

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
        this.refreshSessionService = refreshSessionService;
        this.nicknameGenerator = nicknameGenerator;
    }

    @Transactional(rollbackFor = Exception.class)
    public RegistrationAuthResult register(RegisterRequest request) {
        LambdaQueryWrapper<RoleEntity> roleQuery =
                Wrappers.lambdaQuery(RoleEntity.class)
                        .eq(RoleEntity::getRoleCode, USER_ROLE_CODE)
                        .eq(RoleEntity::getRoleStatus, ACTIVE_STATUS);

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
        account.setAccountStatus(ACTIVE_STATUS);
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
        assignment.setAssignmentStatus(ACTIVE_STATUS);

        int assigned = userRoleMapper.insert(assignment);
        if (assigned != 1) {
            throw new IllegalStateException("用户角色分配未能创建");
        }

        RegisteredUser registeredUser = new RegisteredUser(
                account.getUserId(),
                account.getPhone(),
                account.getNickname(),
                account.getAccountStatus(),
                List.of(USER_ROLE_CODE)
        );

        CreatedRefreshSession createdSession = refreshSessionService.create(
                account.getUserId(),
                account.getTokenVersion(),
                List.of(USER_ROLE_CODE)
        );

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

        return new RegistrationAuthResult(
                registeredUser,
                createdSession.tokenPair()
        );
    }

    private boolean isPhoneUniqueConflict(DuplicateKeyException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause.getMessage() != null
                    && cause.getMessage().contains("uk_user_account_phone")) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}