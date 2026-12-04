package com.sportsvenue.user.account.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.dto.NicknameUpdateRequest;
import com.sportsvenue.user.account.dto.PasswordChangeRequest;
import com.sportsvenue.user.account.dto.PhoneChangeRequest;
import com.sportsvenue.user.account.dto.UserProfile;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.exception.AccountSessionStaleException;
import com.sportsvenue.user.account.exception.AccountStateUnavailableException;
import com.sportsvenue.user.account.exception.CurrentPasswordInvalidException;
import com.sportsvenue.user.account.exception.PasswordUnchangedException;
import com.sportsvenue.user.account.exception.PhoneAlreadyRegisteredException;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.user.security.password.PasswordHasher;
import com.sportsvenue.user.security.session.RefreshSessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 当前用户账号资料服务：基于已认证主体读取与维护用户资料，避免信任客户端传入的用户标识。
 */
@Service
public class AccountService {

    private static final Logger log =
            LoggerFactory.getLogger(AccountService.class);

    private static final String PHONE_UNIQUE_KEY = "uk_user_account_phone";

    private final UserAccountMapper userAccountMapper;
    private final PasswordHasher passwordHasher;
    private final RefreshSessionService refreshSessionService;

    public AccountService(
            UserAccountMapper userAccountMapper,
            PasswordHasher passwordHasher,
            RefreshSessionService refreshSessionService
    ) {
        this.userAccountMapper = userAccountMapper;
        this.passwordHasher = passwordHasher;
        this.refreshSessionService = refreshSessionService;
    }

    /**
     * 查询当前已认证用户的公开资料。
     * 角色列表复用 JwtAuthenticationFilter 刚读取的数据库权威结果，同时再次核对账号状态与 token_version。
     */
    public UserProfile getCurrentUser(AuthenticatedUser currentUser) {
        UserAccountEntity account = loadActiveAccount(currentUser);
        return UserProfile.from(account, currentUser.roles());
    }

    /**
     * 修改当前用户昵称：允许重复昵称；提交当前昵称按成功空操作返回；不递增 token_version。
     */
    public UserProfile updateCurrentNickname(
            AuthenticatedUser currentUser,
            NicknameUpdateRequest request
    ) {
        UserAccountEntity account = loadActiveAccount(currentUser);
        String newNickname = request.getNickname();

        // 新昵称与当前昵称一致时直接返回，不产生额外数据库写入
        if (Objects.equals(account.getNickname(), newNickname)) {
            return UserProfile.from(account, currentUser.roles());
        }

        LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                .eq(UserAccountEntity::getUserId, currentUser.userId())
                .eq(UserAccountEntity::getAccountStatus, AccountStatus.ACTIVE)
                .eq(UserAccountEntity::getTokenVersion, currentUser.tokenVersion())
                .set(UserAccountEntity::getNickname, newNickname)
                .set(UserAccountEntity::getUpdatedByUserId, currentUser.userId())
                .setSql("version = version + 1");

        int updated;
        try {
            updated = userAccountMapper.update(null, update);
        } catch (DataAccessException exception) {
            log.error("更新当前用户昵称失败，userId={}，错误类型={}",
                    currentUser.userId(), exception.getClass().getSimpleName());
            throw new AccountStateUnavailableException();
        }

        if (updated != 1) {
            throw new AccountSessionStaleException();
        }

        account.setNickname(newNickname);
        return UserProfile.from(account, currentUser.roles());
    }

    /**
     * 验证当前密码后更换当前用户登录手机号：
     * 先校验当前密码，再比对手机号；提交当前手机号按成功空操作处理；
     * 实际更换成功后递增 token_version 使该用户所有设备令牌失效，并在事务提交后清理当前设备 Redis 会话。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserProfile changeCurrentPhone(
            AuthenticatedUser currentUser,
            PhoneChangeRequest request
    ) {
        UserAccountEntity account = loadActiveAccount(currentUser);

        // 先校验当前密码，避免通过手机号相同或冲突响应探测其他状态
        if (!passwordHasher.matches(request.getCurrentPassword(), account.getPasswordHash())) {
            throw new CurrentPasswordInvalidException();
        }

        String newPhone = request.getNewPhone();
        // 提交当前手机号按成功空操作处理，不递增 token_version，也不撤销会话
        if (Objects.equals(account.getPhone(), newPhone)) {
            return UserProfile.from(account, currentUser.roles());
        }

        LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                .eq(UserAccountEntity::getUserId, currentUser.userId())
                .eq(UserAccountEntity::getAccountStatus, AccountStatus.ACTIVE)
                .eq(UserAccountEntity::getTokenVersion, currentUser.tokenVersion())
                .set(UserAccountEntity::getPhone, newPhone)
                .set(UserAccountEntity::getUpdatedByUserId, currentUser.userId())
                .setSql("token_version = token_version + 1, version = version + 1");

        int updated;
        try {
            updated = userAccountMapper.update(null, update);
        } catch (DuplicateKeyException exception) {
            if (isPhoneUniqueConflict(exception)) {
                throw new PhoneAlreadyRegisteredException();
            }
            log.error("更换手机号触发未预期唯一约束冲突，userId={}，错误类型={}",
                    currentUser.userId(), exception.getClass().getSimpleName());
            throw new AccountStateUnavailableException();
        } catch (DataAccessException exception) {
            log.error("更换当前用户手机号失败，userId={}，错误类型={}",
                    currentUser.userId(), exception.getClass().getSimpleName());
            throw new AccountStateUnavailableException();
        }

        if (updated != 1) {
            throw new AccountSessionStaleException();
        }

        // 事务提交后尽力清理当前设备 Redis 会话；所有设备的权威失效已由 token_version + 1 保证
        scheduleCurrentSessionCleanupAfterCommit(currentUser.sessionId());

        account.setPhone(newPhone);
        return UserProfile.from(account, currentUser.roles());
    }

    /**
     * 验证当前密码后修改当前用户登录密码：
     * 先校验当前密码，再校验新密码与当前密码不同；
     * 修改成功后递增 token_version 使该用户所有设备令牌失效，并在事务提交后清理当前设备 Redis 会话。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeCurrentPassword(
            AuthenticatedUser currentUser,
            PasswordChangeRequest request
    ) {
        UserAccountEntity account = loadActiveAccount(currentUser);

        if (!passwordHasher.matches(request.getCurrentPassword(), account.getPasswordHash())) {
            throw new CurrentPasswordInvalidException();
        }

        if (Objects.equals(request.getCurrentPassword(), request.getNewPassword())) {
            throw new PasswordUnchangedException();
        }

        String newPasswordHash = passwordHasher.hash(request.getNewPassword());

        LambdaUpdateWrapper<UserAccountEntity> update = Wrappers.lambdaUpdate(UserAccountEntity.class)
                .eq(UserAccountEntity::getUserId, currentUser.userId())
                .eq(UserAccountEntity::getAccountStatus, AccountStatus.ACTIVE)
                .eq(UserAccountEntity::getTokenVersion, currentUser.tokenVersion())
                .set(UserAccountEntity::getPasswordHash, newPasswordHash)
                .set(UserAccountEntity::getUpdatedByUserId, currentUser.userId())
                .setSql("token_version = token_version + 1, version = version + 1");

        int updated;
        try {
            updated = userAccountMapper.update(null, update);
        } catch (DataAccessException exception) {
            log.error("修改当前用户密码失败，userId={}，错误类型={}",
                    currentUser.userId(), exception.getClass().getSimpleName());
            throw new AccountStateUnavailableException();
        }

        if (updated != 1) {
            throw new AccountSessionStaleException();
        }

        // 事务提交后尽力清理当前设备 Redis 会话；所有设备的权威失效已由 token_version + 1 保证
        scheduleCurrentSessionCleanupAfterCommit(currentUser.sessionId());
    }

    /**
     * 内部批量查询用户昵称映射（key 为 userId 字符串，value 为 nickname）。
     */
    public Map<String, String> getNicknamesByIds(List<Long> userIds) {
        List<Long> distinctIds = userIds == null
                ? List.of()
                : userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        try {
            List<UserAccountEntity> accounts = userAccountMapper.selectList(
                    Wrappers.lambdaQuery(UserAccountEntity.class)
                            .select(UserAccountEntity::getUserId, UserAccountEntity::getNickname)
                            .in(UserAccountEntity::getUserId, distinctIds)
            );
            Map<String, String> result = new HashMap<>(accounts.size());
            for (UserAccountEntity account : accounts) {
                if (account.getUserId() != null
                        && account.getNickname() != null
                        && !account.getNickname().isBlank()) {
                    result.put(account.getUserId().toString(), account.getNickname());
                }
            }
            return result;
        } catch (DataAccessException exception) {
            log.error("批量查询用户昵称失败，count={}，错误类型={}",
                    distinctIds.size(), exception.getClass().getSimpleName());
            throw new AccountStateUnavailableException();
        }
    }

    /**
     * 读取并校验当前已认证用户仍处于 ACTIVE 状态且 token_version 与访问令牌一致。
     */
    private UserAccountEntity loadActiveAccount(AuthenticatedUser currentUser) {
        UserAccountEntity account = findAccountById(currentUser.userId());
        if (account == null
                || !AccountStatus.ACTIVE.equals(account.getAccountStatus())
                || !Objects.equals(account.getTokenVersion(), currentUser.tokenVersion())) {
            throw new AccountSessionStaleException();
        }
        return account;
    }

    private UserAccountEntity findAccountById(Long userId) {
        try {
            return userAccountMapper.selectById(userId);
        } catch (DataAccessException exception) {
            log.error("查询当前用户资料失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AccountStateUnavailableException();
        }
    }

    private void scheduleCurrentSessionCleanupAfterCommit(String sessionId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            revokeCurrentSessionBestEffort(sessionId);
                        }
                    }
            );
            return;
        }
        revokeCurrentSessionBestEffort(sessionId);
    }

    private void revokeCurrentSessionBestEffort(String sessionId) {
        try {
            refreshSessionService.revokeCurrentSession(sessionId);
        } catch (RuntimeException exception) {
            // 数据库 token_version 已提交递增，此处清理失败不影响全端失效语义，仅记录告警
            log.warn("更新账号安全凭据后清理当前设备 Redis 会话失败，sessionId={}，错误类型={}",
                    sessionId, exception.getClass().getSimpleName());
        }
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
