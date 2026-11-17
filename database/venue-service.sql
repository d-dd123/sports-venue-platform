CREATE DATABASE IF NOT EXISTS `sports_venue_venue_db`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `sports_venue_venue_db`;

CREATE TABLE IF NOT EXISTS `merchant` (
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局商家主体ID，主键',
  `business_name` VARCHAR(160) NOT NULL COMMENT '经营主体名称',
  `contact_name` VARCHAR(80) NOT NULL COMMENT '联系人姓名',
  `contact_phone` VARCHAR(32) NOT NULL COMMENT '经营联系手机号',
  `merchant_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '主体状态：PENDING/ACTIVE/REJECTED/DISABLED，由 venue-service 唯一负责',
  `reviewed_by_user_id` BIGINT UNSIGNED NULL COMMENT '审核管理员；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `review_reason` VARCHAR(512) NULL COMMENT '审核或停用说明',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`merchant_id`),
  CONSTRAINT `chk_merchant_status` CHECK (`merchant_status` IN ('PENDING', 'ACTIVE', 'REJECTED', 'DISABLED'))
) ENGINE=InnoDB COMMENT='商家经营主体及其唯一生命周期权威；不存登录账号或 owner_user_id';

CREATE TABLE IF NOT EXISTS `venue` (
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局场馆ID，主键',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service），本地事务校验归属',
  `venue_name` VARCHAR(160) NOT NULL COMMENT '场馆名称',
  `sport_type` VARCHAR(48) NOT NULL COMMENT '运动类型编码',
  `province` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '省级行政区',
  `city` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '城市',
  `district` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '区县',
  `address` VARCHAR(320) NOT NULL DEFAULT '' COMMENT '详细地址',
  `zone_id` VARCHAR(64) NOT NULL COMMENT '场馆所在地 IANA 时区，例如 Asia/Shanghai',
  `review_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '审核状态：PENDING/APPROVED/REJECTED',
  `listing_status` VARCHAR(16) NOT NULL DEFAULT 'UNLISTED' COMMENT '上下架状态：UNLISTED/LISTED/REMOVED',
  `business_status` VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT '营业状态：OPEN/PAUSED/TEMP_CLOSED',
  `schedule_revision` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '当前营业排期规则修订号',
  `pricing_revision` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '当前价格规则修订号',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`venue_id`),
  CONSTRAINT `chk_venue_review_status` CHECK (`review_status` IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT `chk_venue_listing_status` CHECK (`listing_status` IN ('UNLISTED', 'LISTED', 'REMOVED')),
  CONSTRAINT `chk_venue_business_status` CHECK (`business_status` IN ('OPEN', 'PAUSED', 'TEMP_CLOSED'))
) ENGINE=InnoDB COMMENT='场馆当前经营归属、公开状态和规则修订号';

CREATE TABLE IF NOT EXISTS `court` (
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局场地ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service），本地事务校验场馆归属',
  `court_code` VARCHAR(48) NOT NULL COMMENT '场馆内场地编号',
  `court_name` VARCHAR(120) NOT NULL COMMENT '场地名称',
  `sport_type` VARCHAR(48) NOT NULL COMMENT '运动类型编码',
  `court_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '场地状态：ACTIVE/DISABLED',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`court_id`),
  UNIQUE KEY `uk_court_venue_code` (`venue_id`, `court_code`),
  CONSTRAINT `chk_court_status` CHECK (`court_status` IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB COMMENT='场馆内可预约的运动场地';

CREATE TABLE IF NOT EXISTS `venue_merchant_history` (
  `history_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局归属历史ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service）',
  `effective_from` DATETIME(3) NOT NULL COMMENT '归属生效时间，UTC',
  `effective_to` DATETIME(3) NULL COMMENT '归属结束时间，UTC；当前归属为 NULL',
  `transfer_id` VARCHAR(64) NOT NULL COMMENT '归属变更幂等标识',
  `changed_by_user_id` BIGINT UNSIGNED NULL COMMENT '变更操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '记录创建时间，按 UTC 写入',
  PRIMARY KEY (`history_id`),
  UNIQUE KEY `uk_venue_merchant_history_transfer` (`venue_id`, `transfer_id`),
  CONSTRAINT `chk_venue_merchant_history_period` CHECK (`effective_to` IS NULL OR `effective_to` > `effective_from`)
) ENGINE=InnoDB COMMENT='场馆经营主体归属历史；交易订单保留各自商家快照';

CREATE TABLE IF NOT EXISTS `business_schedule_rule` (
  `schedule_rule_version_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的规则版本记录ID，主键',
  `rule_id` BIGINT UNSIGNED NOT NULL COMMENT '同一逻辑规则跨版本稳定ID',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `scope_type` VARCHAR(8) NOT NULL COMMENT '规则范围：VENUE/COURT',
  `court_id` BIGINT UNSIGNED NULL COMMENT 'scope_type=COURT 时逻辑引用 sports_venue_venue_db.court.court_id（venue-service）；VENUE 时必须 NULL',
  `weekday` TINYINT UNSIGNED NOT NULL COMMENT 'ISO 星期：1=周一至7=周日',
  `start_local_minute` SMALLINT UNSIGNED NOT NULL COMMENT '场馆本地分钟轴起点，0..1439',
  `end_local_minute` SMALLINT UNSIGNED NOT NULL COMMENT '本地分钟轴终点，不含终点；跨午夜可大于1440，最大2879',
  `is_open` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1开放、0关闭',
  `valid_from` DATE NOT NULL COMMENT '规则适用起始营业日，场馆本地日期',
  `valid_to` DATE NULL COMMENT '规则适用结束营业日，含当日；NULL表示无结束日',
  `rule_version` INT UNSIGNED NOT NULL COMMENT '同一 rule_id 内递增版本',
  `rule_status` VARCHAR(16) NOT NULL DEFAULT 'CURRENT' COMMENT '规则状态：CURRENT/SUPERSEDED/DISABLED',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`schedule_rule_version_id`),
  UNIQUE KEY `uk_schedule_rule_version` (`rule_id`, `rule_version`),
  CONSTRAINT `chk_schedule_scope` CHECK ((`scope_type` = 'VENUE' AND `court_id` IS NULL) OR (`scope_type` = 'COURT' AND `court_id` IS NOT NULL)),
  CONSTRAINT `chk_schedule_weekday` CHECK (`weekday` BETWEEN 1 AND 7),
  CONSTRAINT `chk_schedule_minutes` CHECK (`start_local_minute` < 1440 AND `end_local_minute` <= 2879 AND `end_local_minute` > `start_local_minute`),
  CONSTRAINT `chk_schedule_is_open` CHECK (`is_open` IN (0, 1)),
  CONSTRAINT `chk_schedule_valid_period` CHECK (`valid_to` IS NULL OR `valid_to` >= `valid_from`),
  CONSTRAINT `chk_schedule_status` CHECK (`rule_status` IN ('CURRENT', 'SUPERSEDED', 'DISABLED'))
) ENGINE=InnoDB COMMENT='按星期生效的常规营业区间；规则冲突由 venue-service 事务拒绝';

CREATE TABLE IF NOT EXISTS `special_date_rule` (
  `special_rule_version_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的特殊日期规则版本ID，主键',
  `rule_id` BIGINT UNSIGNED NOT NULL COMMENT '同一逻辑规则跨版本稳定ID',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `scope_type` VARCHAR(8) NOT NULL COMMENT '规则范围：VENUE/COURT',
  `court_id` BIGINT UNSIGNED NULL COMMENT 'scope_type=COURT 时逻辑引用 sports_venue_venue_db.court.court_id（venue-service）；VENUE 时必须 NULL',
  `business_date` DATE NOT NULL COMMENT '特殊日期，按场馆所在地自然日解释',
  `start_local_minute` SMALLINT UNSIGNED NOT NULL COMMENT '场馆本地分钟轴起点，0..1439',
  `end_local_minute` SMALLINT UNSIGNED NOT NULL COMMENT '本地分钟轴终点，不含终点；跨午夜可大于1440，最大2879',
  `is_open` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1开放、0关闭；已配置特殊日期完整覆盖常规星期规则',
  `rule_version` INT UNSIGNED NOT NULL COMMENT '同一 rule_id 内递增版本',
  `rule_status` VARCHAR(16) NOT NULL DEFAULT 'CURRENT' COMMENT '规则状态：CURRENT/SUPERSEDED/DISABLED',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`special_rule_version_id`),
  UNIQUE KEY `uk_special_rule_version` (`rule_id`, `rule_version`),
  CONSTRAINT `chk_special_scope` CHECK ((`scope_type` = 'VENUE' AND `court_id` IS NULL) OR (`scope_type` = 'COURT' AND `court_id` IS NOT NULL)),
  CONSTRAINT `chk_special_minutes` CHECK (`start_local_minute` < 1440 AND `end_local_minute` <= 2879 AND `end_local_minute` > `start_local_minute`),
  CONSTRAINT `chk_special_is_open` CHECK (`is_open` IN (0, 1)),
  CONSTRAINT `chk_special_status` CHECK (`rule_status` IN ('CURRENT', 'SUPERSEDED', 'DISABLED'))
) ENGINE=InnoDB COMMENT='指定场馆本地营业日的特殊营业区间';

CREATE TABLE IF NOT EXISTS `price_rule` (
  `price_rule_version_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的价格规则版本记录ID，主键',
  `price_rule_id` BIGINT UNSIGNED NOT NULL COMMENT '同一逻辑价格规则跨版本稳定ID',
  `rule_version` INT UNSIGNED NOT NULL COMMENT '同一 price_rule_id 内递增版本',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `price_scope` VARCHAR(16) NOT NULL COMMENT '价格范围：VENUE_DEFAULT/COURT',
  `court_id` BIGINT UNSIGNED NULL COMMENT 'COURT 价格时逻辑引用 sports_venue_venue_db.court.court_id（venue-service）；默认价必须 NULL',
  `calendar_scope` VARCHAR(16) NOT NULL COMMENT '日期维度：WEEKLY/SPECIAL_DATE',
  `weekday` TINYINT UNSIGNED NULL COMMENT 'WEEKLY 时 ISO 星期1..7；SPECIAL_DATE 时 NULL',
  `business_date` DATE NULL COMMENT 'SPECIAL_DATE 时场馆本地日期；WEEKLY 时 NULL',
  `start_local_minute` SMALLINT UNSIGNED NOT NULL COMMENT '价格适用本地分钟轴起点，0..1439',
  `end_local_minute` SMALLINT UNSIGNED NOT NULL COMMENT '价格适用本地分钟轴终点，不含终点；跨午夜可大于1440，最大2879',
  `amount` DECIMAL(12,2) NOT NULL COMMENT '该60分钟片的人民币价格；0.00至9999999999.99元',
  `currency` CHAR(3) NOT NULL DEFAULT 'CNY' COMMENT '币种，v1.0 固定 CNY',
  `rule_status` VARCHAR(16) NOT NULL DEFAULT 'CURRENT' COMMENT '规则状态：CURRENT/SUPERSEDED/DISABLED',
  `effective_from` DATE NOT NULL COMMENT '规则有效起始营业日，含当日',
  `effective_to` DATE NULL COMMENT '规则有效结束营业日，含当日；NULL表示无结束日',
  `created_by_user_id` BIGINT UNSIGNED NULL COMMENT '创建操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `updated_by_user_id` BIGINT UNSIGNED NULL COMMENT '更新操作主体；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`price_rule_version_id`),
  UNIQUE KEY `uk_price_rule_version` (`price_rule_id`, `rule_version`),
  CONSTRAINT `chk_price_scope` CHECK ((`price_scope` = 'VENUE_DEFAULT' AND `court_id` IS NULL) OR (`price_scope` = 'COURT' AND `court_id` IS NOT NULL)),
  CONSTRAINT `chk_price_calendar` CHECK ((`calendar_scope` = 'WEEKLY' AND `weekday` IS NOT NULL AND `weekday` BETWEEN 1 AND 7 AND `business_date` IS NULL) OR (`calendar_scope` = 'SPECIAL_DATE' AND `weekday` IS NULL AND `business_date` IS NOT NULL)),
  CONSTRAINT `chk_price_minutes` CHECK (`start_local_minute` < 1440 AND `end_local_minute` <= 2879 AND `end_local_minute` > `start_local_minute`),
  CONSTRAINT `chk_price_amount` CHECK (`amount` >= 0.00 AND `currency` = 'CNY'),
  CONSTRAINT `chk_price_period` CHECK (`effective_to` IS NULL OR `effective_to` >= `effective_from`),
  CONSTRAINT `chk_price_status` CHECK (`rule_status` IN ('CURRENT', 'SUPERSEDED', 'DISABLED'))
) ENGINE=InnoDB COMMENT='场馆默认价/场地专属价的版本化星期或特殊日期规则';

CREATE TABLE IF NOT EXISTS `venue_audit_log` (
  `audit_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局审计ID，主键',
  `operator_user_id` BIGINT UNSIGNED NULL COMMENT '操作账号；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `action` VARCHAR(64) NOT NULL COMMENT '操作编码',
  `target_type` VARCHAR(48) NOT NULL COMMENT '目标类型：MERCHANT/VENUE/COURT/RULE等',
  `target_id` VARCHAR(96) NOT NULL COMMENT '目标业务ID文本，不建立跨表或跨服务外键',
  `before_version` BIGINT UNSIGNED NULL COMMENT '变更前业务版本',
  `after_version` BIGINT UNSIGNED NULL COMMENT '变更后业务版本',
  `result` VARCHAR(16) NOT NULL COMMENT '操作结果：SUCCESS/FAILED',
  `reason` VARCHAR(512) NULL COMMENT '操作原因或失败摘要',
  `occurred_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发生时间，按 UTC 写入',
  `trace_id` VARCHAR(64) NULL COMMENT '链路追踪标识',
  PRIMARY KEY (`audit_id`),
  CONSTRAINT `chk_venue_audit_result` CHECK (`result` IN ('SUCCESS', 'FAILED'))
) ENGINE=InnoDB COMMENT='商家主体、场馆、归属、排期和价格变更的追加式审计';
