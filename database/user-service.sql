CREATE DATABASE IF NOT EXISTS `sports_venue_user_db`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `sports_venue_user_db`;

CREATE TABLE IF NOT EXISTS `user_account` (
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局用户ID，主键',
  `phone` VARCHAR(11) NOT NULL COMMENT '登录手机号：中国大陆11位数字，当前数据库内唯一',
  `password_hash` VARCHAR(255) NOT NULL COMMENT '密码安全摘要，不存储明文密码',
  `nickname` VARCHAR(32) NOT NULL COMMENT '用户昵称，可重复；2至32个Unicode字母/数字、下划线或连字符；默认昵称为“用户”加8位随机小写十六进制字符',
  `account_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '账号状态：ACTIVE/DISABLED，由 user-service 负责',
  `token_version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT 'JWT授权版本；账号停用、角色分配变更或成功更换手机号时递增以失效旧访问令牌和刷新会话',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service），为空表示自助注册',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '最近更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `uk_user_account_phone` (`phone`),
  CONSTRAINT `chk_user_account_phone_format` CHECK (`phone` REGEXP '^[0-9]{11}$'),
  CONSTRAINT `chk_user_account_status` CHECK (`account_status` IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB COMMENT='登录身份；不区分普通用户、商家或管理员账号类型';

CREATE TABLE IF NOT EXISTS `role` (
  `role_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局角色ID，主键',
  `role_code` VARCHAR(48) NOT NULL COMMENT '唯一角色编码，例如 USER、PLATFORM_ADMIN',
  `role_name` VARCHAR(64) NOT NULL COMMENT '角色显示名称',
  `role_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '角色状态：ACTIVE/DISABLED',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`role_id`),
  UNIQUE KEY `uk_role_code` (`role_code`),
  CONSTRAINT `chk_role_status` CHECK (`role_status` IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB COMMENT='全局角色字典；商家 OWNER 由 scoped membership 表达';

CREATE TABLE IF NOT EXISTS `user_role` (
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service），本地账号关系',
  `role_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.role.role_id（user-service），本地角色关系',
  `granted_by_user_id` BIGINT UNSIGNED NULL COMMENT '授权操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `granted_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '授权时间，按 UTC 写入',
  `revoked_at` DATETIME(3) NULL COMMENT '撤销时间，按 UTC 写入',
  `assignment_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '分配状态：ACTIVE/REVOKED',
  PRIMARY KEY (`user_id`, `role_id`),
  CONSTRAINT `chk_user_role_status` CHECK (`assignment_status` IN ('ACTIVE', 'REVOKED')),
  CONSTRAINT `chk_user_role_revoked_at` CHECK ((`assignment_status` = 'ACTIVE' AND `revoked_at` IS NULL) OR (`assignment_status` = 'REVOKED' AND `revoked_at` IS NOT NULL))
) ENGINE=InnoDB COMMENT='账号多角色分配；账号与角色均由 user-service 本地事务校验';

CREATE TABLE IF NOT EXISTS `merchant_membership` (
  `membership_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局成员关系ID，主键',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service），跨服务接口校验主体状态',
  `member_role` VARCHAR(16) NOT NULL DEFAULT 'OWNER' COMMENT '主体内角色；v1.0 仅 OWNER',
  `access_scope` VARCHAR(32) NOT NULL DEFAULT 'OPERATE_AND_HISTORY' COMMENT '授权范围：OPERATE_AND_HISTORY/HISTORY_READ',
  `owner_guard_merchant_id` BIGINT UNSIGNED NULL COMMENT '当前 OWNER 的唯一性守卫；值对应 sports_venue_venue_db.merchant.merchant_id（venue-service），历史授权为 NULL',
  `membership_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '成员授权状态：PENDING/ACTIVE/REVOKED，由 user-service 负责',
  `granted_by_user_id` BIGINT UNSIGNED NULL COMMENT '授权操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `granted_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '授权创建时间，按 UTC 写入',
  `revoked_at` DATETIME(3) NULL COMMENT '撤销时间，按 UTC 写入',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`membership_id`),
  UNIQUE KEY `uk_membership_user_merchant_role` (`user_id`, `merchant_id`, `member_role`),
  UNIQUE KEY `uk_membership_owner_guard` (`owner_guard_merchant_id`),
  CONSTRAINT `chk_membership_role` CHECK (`member_role` = 'OWNER'),
  CONSTRAINT `chk_membership_scope` CHECK (`access_scope` IN ('OPERATE_AND_HISTORY', 'HISTORY_READ')),
  CONSTRAINT `chk_membership_status` CHECK (`membership_status` IN ('PENDING', 'ACTIVE', 'REVOKED')),
  CONSTRAINT `chk_membership_owner_guard` CHECK (`owner_guard_merchant_id` IS NULL OR (`member_role` = 'OWNER' AND `owner_guard_merchant_id` = `merchant_id`)),
  CONSTRAINT `chk_membership_revoked_at` CHECK ((`membership_status` = 'REVOKED' AND `revoked_at` IS NOT NULL) OR (`membership_status` <> 'REVOKED' AND `revoked_at` IS NULL))
) ENGINE=InnoDB COMMENT='账号到商家经营主体的授权关系；不复制商家主体状态';

CREATE TABLE IF NOT EXISTS `admin_audit_log` (
  `audit_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局审计ID，主键',
  `operator_user_id` BIGINT UNSIGNED NULL COMMENT '操作账号；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `action` VARCHAR(64) NOT NULL COMMENT '操作编码',
  `target_type` VARCHAR(48) NOT NULL COMMENT '目标类型',
  `target_id` VARCHAR(96) NOT NULL COMMENT '目标业务ID文本，不建立外键',
  `result` VARCHAR(16) NOT NULL COMMENT '操作结果：SUCCESS/FAILED',
  `reason` VARCHAR(512) NULL COMMENT '操作原因或失败摘要，不得包含密码等凭证',
  `occurred_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间，按 UTC 写入',
  `trace_id` VARCHAR(64) NULL COMMENT '链路追踪标识',
  PRIMARY KEY (`audit_id`),
  CONSTRAINT `chk_user_audit_result` CHECK (`result` IN ('SUCCESS', 'FAILED'))
) ENGINE=InnoDB COMMENT='账号、角色和成员授权的追加式审计记录';

INSERT INTO `role` (`role_id`, `role_code`, `role_name`)
SELECT 1, 'USER', '普通用户'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `role` WHERE `role_code` = 'USER');

INSERT INTO `role` (`role_id`, `role_code`, `role_name`)
SELECT 2, 'PLATFORM_ADMIN', '平台管理员'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `role` WHERE `role_code` = 'PLATFORM_ADMIN');
