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
  KEY `idx_user_status_created` (`account_status`, `created_at` DESC, `user_id` DESC),
  CONSTRAINT `chk_user_account_phone_format` CHECK (`phone` REGEXP '^[0-9]{11}$'),
  CONSTRAINT `chk_user_account_status` CHECK (`account_status` IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB COMMENT='登录身份；不区分普通用户、商家或管理员账号类型';

CREATE TABLE IF NOT EXISTS `role` (
  `role_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局角色ID，主键',
  `role_code` VARCHAR(48) NOT NULL COMMENT '唯一角色编码，例如 USER、MERCHANT、PLATFORM_ADMIN',
  `role_name` VARCHAR(64) NOT NULL COMMENT '角色显示名称',
  `role_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '角色状态：ACTIVE/DISABLED',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`role_id`),
  UNIQUE KEY `uk_role_code` (`role_code`),
  CONSTRAINT `chk_role_status` CHECK (`role_status` IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB COMMENT='全局角色字典：包含 USER、MERCHANT、PLATFORM_ADMIN';

CREATE TABLE IF NOT EXISTS `user_role` (
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service），本地账号关系',
  `role_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.role.role_id（user-service），本地角色关系',
  `granted_by_user_id` BIGINT UNSIGNED NULL COMMENT '授权操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `granted_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '授权时间，按 UTC 写入',
  `revoked_at` DATETIME(3) NULL COMMENT '撤销时间，按 UTC 写入',
  `assignment_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '分配状态：ACTIVE/REVOKED',
  PRIMARY KEY (`user_id`, `role_id`),
  KEY `idx_user_role_role_status` (`role_id`, `assignment_status`, `user_id`),
  CONSTRAINT `chk_user_role_status` CHECK (`assignment_status` IN ('ACTIVE', 'REVOKED')),
  CONSTRAINT `chk_user_role_revoked_at` CHECK ((`assignment_status` = 'ACTIVE' AND `revoked_at` IS NULL) OR (`assignment_status` = 'REVOKED' AND `revoked_at` IS NOT NULL))
) ENGINE=InnoDB COMMENT='账号多角色分配；账号与角色均由 user-service 本地事务校验';

CREATE TABLE IF NOT EXISTS `merchant_membership` (
  `membership_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局成员关系ID，主键',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service）；一账号最多归属一个商家',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service）；一商家可关联多个成员账号',
  `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '成员关系状态：ACTIVE/REVOKED',
  `granted_by_user_id` BIGINT UNSIGNED NULL COMMENT '授权操作管理员；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`membership_id`),
  UNIQUE KEY `uk_membership_user` (`user_id`),
  KEY `idx_membership_merchant` (`merchant_id`),
  CONSTRAINT `chk_membership_status` CHECK (`status` IN ('ACTIVE', 'REVOKED'))
) ENGINE=InnoDB COMMENT='用户账号与商家主体的归属关系（一账号最多归属一个商家，一商家可含多个平等权限账号）';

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

INSERT INTO `role` (`role_id`, `role_code`, `role_name`)
SELECT 3, 'MERCHANT', '商家'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `role` WHERE `role_code` = 'MERCHANT');
