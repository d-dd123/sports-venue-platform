package com.sportsvenue.user.config;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.user.account.constant.AccountStatus;
import com.sportsvenue.user.account.entity.UserAccountEntity;
import com.sportsvenue.user.account.mapper.UserAccountMapper;
import com.sportsvenue.user.role.constant.RoleCode;
import com.sportsvenue.user.role.mapper.UserRoleMapper;
import com.sportsvenue.user.role.service.RoleService;
import com.sportsvenue.user.security.authz.AuthorizationSnapshotCacheService;
import com.sportsvenue.user.security.password.PasswordHasher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 受控的首个平台管理员启动初始化器：
 * 仅当 {@code bootstrap.admin.enabled=true} 且库中尚无有效 PLATFORM_ADMIN 时幂等创建首个管理员账号，
 * 不暴露任何公开注册管理员的 HTTP 接口；日志不输出手机号或密码明文。
 */
@Component
@EnableConfigurationProperties(BootstrapAdminProperties.class)
public class PlatformAdminInitializer implements ApplicationRunner {

    private static final Logger log =
            LoggerFactory.getLogger(PlatformAdminInitializer.class);

    private static final Pattern CHINA_MOBILE_PATTERN = Pattern.compile("^[0-9]{11}$");
    private static final int MIN_PASSWORD_CODE_POINTS = 8;
    private static final int MAX_PASSWORD_UTF8_BYTES = 72;

    private final BootstrapAdminProperties properties;
    private final UserAccountMapper userAccountMapper;
    private final UserRoleMapper userRoleMapper;
    private final RoleService roleService;
    private final PasswordHasher passwordHasher;
    private final AuthorizationSnapshotCacheService authorizationSnapshotCacheService;
    private final TransactionTemplate transactionTemplate;

    public PlatformAdminInitializer(
            BootstrapAdminProperties properties,
            UserAccountMapper userAccountMapper,
            UserRoleMapper userRoleMapper,
            RoleService roleService,
            PasswordHasher passwordHasher,
            AuthorizationSnapshotCacheService authorizationSnapshotCacheService,
            PlatformTransactionManager transactionManager
    ) {
        this.properties = properties;
        this.userAccountMapper = userAccountMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleService = roleService;
        this.passwordHasher = passwordHasher;
        this.authorizationSnapshotCacheService = authorizationSnapshotCacheService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled()) {
            return;
        }

        transactionTemplate.executeWithoutResult(status -> initializeIfAbsent());
    }

    private void initializeIfAbsent() {
        if (userRoleMapper.countActiveUsersByRoleCode(RoleCode.PLATFORM_ADMIN) > 0) {
            return;
        }

        validateCredentials();

        UserAccountEntity existing = userAccountMapper.selectOne(
                Wrappers.lambdaQuery(UserAccountEntity.class)
                        .eq(UserAccountEntity::getPhone, properties.getPhone())
        );

        final Long adminUserId;
        if (existing == null) {
            UserAccountEntity account = new UserAccountEntity();
            account.setPhone(properties.getPhone());
            account.setPasswordHash(passwordHasher.hash(properties.getPassword()));
            String nickname = properties.getNickname() == null || properties.getNickname().isBlank()
                    ? "平台管理员"
                    : properties.getNickname().trim();
            account.setNickname(nickname);
            account.setAccountStatus(AccountStatus.ACTIVE);
            account.setTokenVersion(0L);
            account.setCreatedByUserId(null);
            account.setUpdatedByUserId(null);
            account.setVersion(0L);

            if (userAccountMapper.insert(account) != 1) {
                throw new IllegalStateException("初始化首个平台管理员账号失败");
            }
            adminUserId = account.getUserId();

            roleService.ensureActiveRoleAssigned(adminUserId, RoleCode.USER, adminUserId);
            roleService.ensureActiveRoleAssigned(adminUserId, RoleCode.PLATFORM_ADMIN, adminUserId);
        } else {
            if (!AccountStatus.ACTIVE.equals(existing.getAccountStatus())) {
                throw new IllegalStateException("bootstrap.admin.phone 对应账号已停用，无法初始化为平台管理员");
            }
            adminUserId = existing.getUserId();
            roleService.ensureActiveRoleAssigned(adminUserId, RoleCode.USER, adminUserId);
            boolean newlyAssigned =
                    roleService.ensureActiveRoleAssigned(adminUserId, RoleCode.PLATFORM_ADMIN, adminUserId);
            if (newlyAssigned) {
                LambdaUpdateWrapper<UserAccountEntity> bump = Wrappers.lambdaUpdate(UserAccountEntity.class)
                        .eq(UserAccountEntity::getUserId, adminUserId)
                        .set(UserAccountEntity::getUpdatedByUserId, adminUserId)
                        .setSql("token_version = token_version + 1, version = version + 1");
                userAccountMapper.update(null, bump);
                authorizationSnapshotCacheService.evictAfterCommit(adminUserId);
            }
        }

        log.info("已完成首个平台管理员账号初始化，userId={}", adminUserId);
    }

    private void validateCredentials() {
        String phone = properties.getPhone();
        String password = properties.getPassword();
        if (phone == null || !CHINA_MOBILE_PATTERN.matcher(phone).matches()) {
            throw new IllegalStateException("bootstrap.admin.phone 必须是 11 位中国大陆数字手机号");
        }
        if (password == null
                || password.codePointCount(0, password.length()) < MIN_PASSWORD_CODE_POINTS
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_UTF8_BYTES) {
            throw new IllegalStateException("bootstrap.admin.password 至少需要 8 个字符且不超过 72 个 UTF-8 字节");
        }
    }
}
