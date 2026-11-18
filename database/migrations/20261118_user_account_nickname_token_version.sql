-- Incremental update for the already-created sports_venue_user_db schema.
-- Run only after confirming nickname and token_version are absent.
USE `sports_venue_user_db`;

ALTER TABLE `user_account`
  ADD COLUMN `nickname` VARCHAR(32) NULL
    COMMENT '用户昵称，可重复；2至32个Unicode字母/数字、下划线或连字符；默认昵称为“用户”加8位随机小写十六进制字符' AFTER `password_hash`,
  ADD COLUMN `token_version` BIGINT UNSIGNED NOT NULL DEFAULT 0
    COMMENT 'JWT授权版本；账号停用、角色分配变更或成功更换手机号时递增以失效旧访问令牌和刷新会话' AFTER `account_status`;

-- Preserve every existing non-empty nickname. Legacy rows without one receive
-- a deterministic 10-code-point nickname derived from the account ID.
UPDATE `user_account`
SET `nickname` = CONCAT('用户', LPAD(LOWER(HEX(MOD(`user_id`, 4294967296))), 8, '0'))
WHERE `nickname` IS NULL OR `nickname` = '';

ALTER TABLE `user_account`
  MODIFY COLUMN `nickname` VARCHAR(32) NOT NULL
    COMMENT '用户昵称，可重复；2至32个Unicode字母/数字、下划线或连字符；默认昵称为“用户”加8位随机小写十六进制字符';
