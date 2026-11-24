package com.sportsvenue.user.auth.service;

import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.auth.exception.AuthSessionStaleException;
import com.sportsvenue.user.auth.exception.AuthStateUnavailableException;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import com.sportsvenue.user.security.jwt.InvalidAccessTokenException;
import com.sportsvenue.user.security.jwt.JwtTokenService;
import com.sportsvenue.user.security.jwt.ParsedAccessToken;
import com.sportsvenue.user.security.session.RefreshSessionService;
import com.sportsvenue.user.shared.web.AuthenticatedUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Access Token 权威认证服务：
 * 依次完成 Bearer 提取 -> JWT 验签 -> Redis 撤销检查 -> 数据库账号状态与 token_version 核对 -> 加载最新全局角色。
 */
@Service
public class AccessTokenAuthService {

    private static final Logger log =
            LoggerFactory.getLogger(AccessTokenAuthService.class);

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenService jwtTokenService;
    private final RefreshSessionService refreshSessionService;
    private final UserAccountMapper userAccountMapper;
    private final UserRoleMapper userRoleMapper;

    public AccessTokenAuthService(
            JwtTokenService jwtTokenService,
            RefreshSessionService refreshSessionService,
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper
    ) {
        this.jwtTokenService = jwtTokenService;
        this.refreshSessionService = refreshSessionService;
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
    }

    /**
     * 校验 Authorization 请求头并返回权威的已认证用户上下文。
     */
    public AuthenticatedUser authenticate(String authorizationHeader) {
        String token = extractBearerToken(authorizationHeader);

        // 1. 校验 HS256 签名、iss/aud/exp 及必要声明
        ParsedAccessToken parsed = jwtTokenService.parse(token);

        // 2. 检查 sid / jti 是否已被显式撤销（如用户退出当前会话）；Redis 异常时按 fail-closed 抛出 503
        if (refreshSessionService.isAccessTokenRevoked(parsed.sessionId(), parsed.tokenId())) {
            throw new AuthSessionStaleException();
        }

        // 3. 查询数据库权威账号状态，核对 ACTIVE 且 token_version 未变更
        UserAccountEntity account = findAccountById(parsed.userId());
        if (account == null
                || !AccountStatus.ACTIVE.equals(account.getAccountStatus())
                || !Objects.equals(account.getTokenVersion(), parsed.tokenVersion())) {
            throw new AuthSessionStaleException();
        }

        // 4. 读取数据库当前生效的全局角色，不盲信令牌内可能陈旧的角色声明
        List<String> roles = findActiveGlobalRoles(account.getUserId());
        if (roles.isEmpty()) {
            log.error("鉴权用户缺少有效全局角色，userId={}", account.getUserId());
            throw new AuthStateUnavailableException();
        }

        return new AuthenticatedUser(
                account.getUserId(),
                parsed.sessionId(),
                parsed.tokenId(),
                roles,
                account.getTokenVersion(),
                parsed.expiresAt()
        );
    }

    private String extractBearerToken(String authorizationHeader) {
        if (authorizationHeader == null
                || authorizationHeader.length() <= BEARER_PREFIX.length()
                || !authorizationHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            throw new InvalidAccessTokenException();
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty() || containsWhitespace(token)) {
            throw new InvalidAccessTokenException();
        }
        return token;
    }

    private boolean containsWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private UserAccountEntity findAccountById(Long userId) {
        try {
            return userAccountMapper.selectById(userId);
        } catch (DataAccessException exception) {
            log.error("鉴权查询账号失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AuthStateUnavailableException();
        }
    }

    private List<String> findActiveGlobalRoles(Long userId) {
        try {
            List<String> roles = userRoleMapper.findActiveRoleCodesByUserId(userId);
            return roles == null ? List.of() : List.copyOf(roles);
        } catch (DataAccessException exception) {
            log.error("鉴权查询用户角色失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new AuthStateUnavailableException();
        }
    }
}
