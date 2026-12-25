package com.sportsvenue.user.auth.service;

import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.auth.dto.UserAuthorizationState;
import com.sportsvenue.user.auth.exception.AuthStateUnavailableException;
import com.sportsvenue.user.auth.exception.UserNotFoundException;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import com.sportsvenue.user.security.authz.AuthorizationSnapshotCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 服务间权威授权状态查询服务：返回账号状态、最新全局角色与 token_version。
 */
@Service
public class InternalAuthorizationService {

    private static final Logger log =
            LoggerFactory.getLogger(InternalAuthorizationService.class);

    private final UserAccountMapper userAccountMapper;
    private final UserRoleMapper userRoleMapper;
    private final AuthorizationSnapshotCacheService authorizationSnapshotCacheService;

    public InternalAuthorizationService(
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper,
            AuthorizationSnapshotCacheService authorizationSnapshotCacheService
    ) {
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
        this.authorizationSnapshotCacheService = authorizationSnapshotCacheService;
    }

    /**
     * 查询指定用户的权威授权状态。
     */
    public UserAuthorizationState getAuthorizationState(Long userId) {
        final UserAccountEntity account;
        final List<String> roles;
        try {
            account = userAccountMapper.selectById(userId);
            if (account == null) {
                throw new UserNotFoundException();
            }
            List<String> loaded = userRoleMapper.findActiveRoleCodesByUserId(userId);
            roles = loaded == null ? List.of() : loaded;
        } catch (DataAccessException exception) {
            log.error("内部查询用户授权状态失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AuthStateUnavailableException();
        }

        authorizationSnapshotCacheService.putIfNewer(
                account.getUserId(),
                account.getAccountStatus(),
                roles,
                account.getTokenVersion()
        );

        return new UserAuthorizationState(
                account.getUserId().toString(),
                account.getAccountStatus(),
                roles,
                account.getTokenVersion()
        );
    }
}
