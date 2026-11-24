package com.sportsvenue.user.account.service;

import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.dto.UserProfile;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.exception.AccountSessionStaleException;
import com.sportsvenue.user.account.exception.AccountStateUnavailableException;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.shared.web.AuthenticatedUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * 当前用户账号资料服务：基于已认证主体读取用户资料，避免信任客户端传入的用户标识。
 */
@Service
public class AccountService {

    private static final Logger log =
            LoggerFactory.getLogger(AccountService.class);

    private final UserAccountMapper userAccountMapper;

    public AccountService(UserAccountMapper userAccountMapper) {
        this.userAccountMapper = userAccountMapper;
    }

    /**
     * 查询当前已认证用户的公开资料。
     * 角色列表复用 JwtAuthenticationFilter 刚读取的数据库权威结果，同时再次核对账号状态与 token_version。
     */
    public UserProfile getCurrentUser(AuthenticatedUser currentUser) {
        UserAccountEntity account = findAccountById(currentUser.userId());
        if (account == null
                || !AccountStatus.ACTIVE.equals(account.getAccountStatus())
                || !Objects.equals(account.getTokenVersion(), currentUser.tokenVersion())) {
            throw new AccountSessionStaleException();
        }
        return UserProfile.from(account, currentUser.roles());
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
}
