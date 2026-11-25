package com.sportsvenue.user.auth.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.dto.UserProfile;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.auth.dto.AuthResult;
import com.sportsvenue.user.auth.dto.LoginRequest;
import com.sportsvenue.user.auth.dto.RefreshRequest;
import com.sportsvenue.user.auth.exception.AccountDisabledException;
import com.sportsvenue.user.auth.exception.AuthSessionStaleException;
import com.sportsvenue.user.auth.exception.AuthStateUnavailableException;
import com.sportsvenue.user.auth.exception.InvalidCredentialsException;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.user.security.dto.TokenPair;
import com.sportsvenue.user.security.password.PasswordHasher;
import com.sportsvenue.user.security.session.CreatedRefreshSession;
import com.sportsvenue.user.security.session.RefreshSessionService;
import com.sportsvenue.user.security.session.RefreshSessionSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 认证会话编排服务：负责手机号密码登录、退出当前会话以及刷新令牌轮换。
 */
@Service
public class AuthSessionService {

    private static final Logger log =
            LoggerFactory.getLogger(AuthSessionService.class);

    private final UserAccountMapper userAccountMapper;
    private final UserRoleMapper userRoleMapper;
    private final PasswordHasher passwordHasher;
    private final RefreshSessionService refreshSessionService;

    public AuthSessionService(
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper,
            PasswordHasher passwordHasher,
            RefreshSessionService refreshSessionService
    ) {
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordHasher = passwordHasher;
        this.refreshSessionService = refreshSessionService;
    }

    /**
     * 执行登录并返回用户信息及令牌对。
     * 本方法对 MySQL 仅执行只读查询，不开启写事务，避免在 BCrypt 计算和 Redis 写入期间长期占用数据库连接。
     */
    public AuthResult login(LoginRequest request) {
        UserAccountEntity account = findAccountByPhone(request.getPhone());

        // 账号不存在或密码不匹配时统一返回 401，不泄露手机号注册状态
        if (account == null
                || !passwordHasher.matches(request.getPassword(), account.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        // 密码通过后再校验账号状态，避免未认证请求枚举被停用账号
        if (!AccountStatus.ACTIVE.equals(account.getAccountStatus())) {
            throw new AccountDisabledException();
        }

        // 仅加载生效的全局角色（USER / PLATFORM_ADMIN），不包含商家 OWNER 成员授权
        List<String> roles = findActiveGlobalRoles(account.getUserId());
        if (roles.isEmpty()) {
            log.error("登录用户缺少有效全局角色，userId={}", account.getUserId());
            throw new AuthStateUnavailableException();
        }

        // 每次登录创建独立的 Redis 会话（支持多端登录）并签发 JWT
        CreatedRefreshSession createdSession = refreshSessionService.create(
                account.getUserId(),
                account.getTokenVersion(),
                roles
        );

        UserProfile userProfile = UserProfile.from(account, roles);

        return new AuthResult(userProfile, createdSession.tokenPair());
    }

    /**
     * 退出当前登录会话：原子删除当前 sid 对应的 Redis Session 与 Refresh Token 映射。
     * 不影响同一用户在其他设备的独立会话，不修改数据库 token_version，也不记录管理员审计日志。
     */
    public void logout(AuthenticatedUser currentUser) {
        refreshSessionService.revokeCurrentSession(currentUser.sessionId());
    }

    /**
     * 使用 Refresh Token 轮换新令牌对：
     * 校验 Redis 会话存在性、数据库账号 ACTIVE 状态与 token_version 一致性，
     * 通过 Redis Lua 脚本保持原 sid 不变并原子替换旧 Refresh 映射；
     * 旧 Access Token 可继续使用至其自身 JWT 过期。
     */
    public TokenPair refresh(RefreshRequest request) {
        RefreshSessionSnapshot snapshot = refreshSessionService
                .loadByRefreshToken(request.getRefreshToken())
                .orElseThrow(AuthSessionStaleException::new);

        // 校验数据库最新账号状态与权威 token_version
        UserAccountEntity account = findAccountById(snapshot.userId());
        if (account == null
                || !AccountStatus.ACTIVE.equals(account.getAccountStatus())
                || !Objects.equals(account.getTokenVersion(), snapshot.tokenVersionAtIssue())) {
            // 账号不存在、已停用或 token_version 已变更时清理该失效会话，并拒绝签发新令牌
            refreshSessionService.revokeCurrentSession(snapshot.sessionId());
            throw new AuthSessionStaleException();
        }

        List<String> roles = findActiveGlobalRoles(account.getUserId());
        if (roles.isEmpty()) {
            log.error("刷新令牌用户缺少有效全局角色，userId={}", account.getUserId());
            throw new AuthStateUnavailableException();
        }

        // 在同一 sid 维度执行 Lua 原子轮换；若并发被退出或被重复消费，返回 401
        return refreshSessionService
                .rotate(snapshot, account.getTokenVersion(), roles)
                .orElseThrow(AuthSessionStaleException::new);
    }

    /**
     * 按登录手机号查询账号；数据库访问异常统一转换为认证服务不可用（503）。
     */
    private UserAccountEntity findAccountByPhone(String phone) {
        try {
            return userAccountMapper.selectOne(
                    Wrappers.lambdaQuery(UserAccountEntity.class)
                            .eq(UserAccountEntity::getPhone, phone)
            );
        } catch (DataAccessException exception) {
            log.error("登录查询账号失败，错误类型={}", exception.getClass().getSimpleName());
            throw new AuthStateUnavailableException();
        }
    }

    /**
     * 按用户 ID 查询账号；数据库访问异常统一转换为认证服务不可用（503）。
     */
    private UserAccountEntity findAccountById(Long userId) {
        try {
            return userAccountMapper.selectById(userId);
        } catch (DataAccessException exception) {
            log.error("刷新令牌查询账号失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AuthStateUnavailableException();
        }
    }

    /**
     * 查询用户当前生效的全部全局角色编码。
     */
    private List<String> findActiveGlobalRoles(Long userId) {
        try {
            List<String> roles = userRoleMapper.findActiveRoleCodesByUserId(userId);
            return roles == null ? List.of() : List.copyOf(roles);
        } catch (DataAccessException exception) {
            log.error("查询用户全局角色失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AuthStateUnavailableException();
        }
    }
}
