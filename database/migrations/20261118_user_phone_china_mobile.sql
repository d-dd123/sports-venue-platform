-- Existing sports_venue_user_db schema only.
-- Before execution, confirm every existing user_account.phone contains exactly
-- 11 ASCII digits. This script is not idempotent; run once after preflight.
USE `sports_venue_user_db`;

ALTER TABLE `user_account`
  MODIFY COLUMN `phone` VARCHAR(11) NOT NULL
    COMMENT '登录手机号：中国大陆11位数字，当前数据库内唯一',
  ADD CONSTRAINT `chk_user_account_phone_format`
    CHECK (`phone` REGEXP '^[0-9]{11}$');
