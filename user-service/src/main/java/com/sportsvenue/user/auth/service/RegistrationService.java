package com.sportsvenue.user.auth.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * 用户注册编排服务：创建账号、授予 USER 角色并签发首个登录会话。
 * 将 BCrypt 哈希与 Redis 会话创建移出数据库事务，仅用极短事务原子写入 user_account 与 user_role。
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
    private final TransactionTemplate transactionTemplate;

    public RegistrationService(
            RoleMapper roleMapper,
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper,
            PasswordHasher passwordHasher,
            DefaultNicknameGenerator nicknameGenerator,
            RefreshSessionService refreshSessionService,
            PlatformTransactionManager transactionManager
    ) {
        this.roleMapper = roleMapper;
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordHasher = passwordHasher;
        this.nicknameGenerator = nicknameGenerator;
        this.refreshSessionService = refreshSessionService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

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
        String passwordHash = passwordHasher.hash(request.getPassword());
        long userId = IdWorker.getId();
        List<String> roles = List.of(RoleCode.USER);

        // 先在 DB 事务外创建 Redis 会话：若 Redis 不可用则直接失败，既不占 DB 连接也不残留孤立账号
        CreatedRefreshSession createdSession = refreshSessionService.create(
                userId,
                0L,
                roles
        );

        UserAccountEntity account = new UserAccountEntity();
        account.setUserId(userId);
        account.setPhone(request.getPhone());
        account.setPasswordHash(passwordHash);
        account.setNickname(nickname);
        account.setAccountStatus(AccountStatus.ACTIVE);
        account.setTokenVersion(0L);
        account.setCreatedByUserId(null);
        account.setUpdatedByUserId(null);
        account.setVersion(0L);

        try {
            transactionTemplate.executeWithoutResult(status -> {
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
                assignment.setUserId(userId);
                assignment.setRoleId(userRole.getRoleId());
                assignment.setGrantedByUserId(null);
                assignment.setRevokedAt(null);
                assignment.setAssignmentStatus(RoleStatus.ASSIGNMENT_ACTIVE);

                int assigned = userRoleMapper.insert(assignment);
                if (assigned != 1) {
                    throw new IllegalStateException("用户角色分配未能创建");
                }
            });
        } catch (Throwable ex) {
            refreshSessionService.removeCreatedSession(createdSession);
            throw ex;
        }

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
