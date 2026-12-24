CREATE DATABASE IF NOT EXISTS `sports_venue_venue_db`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `sports_venue_venue_db`;

CREATE TABLE IF NOT EXISTS `merchant` (
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局商家主体ID，主键',
  `applicant_user_id` BIGINT UNSIGNED NOT NULL COMMENT '申请提交人账号ID；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）；支持驳回后原记录修改重申',
  `business_name` VARCHAR(160) NOT NULL COMMENT '经营主体名称',
  `contact_name` VARCHAR(80) NOT NULL COMMENT '联系人姓名',
  `contact_phone` VARCHAR(11) NOT NULL COMMENT '经营联系手机号：中国大陆11位数字',
  `merchant_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '主体状态：PENDING/ACTIVE/REJECTED/DISABLED，由 venue-service 唯一负责',
  `reviewed_by_user_id` BIGINT UNSIGNED NULL COMMENT '审核管理员；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `review_reason` VARCHAR(512) NULL COMMENT '审核或停用说明',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`merchant_id`),
  UNIQUE KEY `uk_merchant_applicant_user` (`applicant_user_id`),
  KEY `idx_merchant_status_created` (`merchant_status`, `created_at` DESC),
  CONSTRAINT `chk_merchant_contact_phone` CHECK (`contact_phone` REGEXP '^[0-9]{11}$'),
  CONSTRAINT `chk_merchant_status` CHECK (`merchant_status` IN ('PENDING', 'ACTIVE', 'REJECTED', 'DISABLED'))
) ENGINE=InnoDB COMMENT='商家经营主体及入驻申请生命周期权威';

CREATE TABLE IF NOT EXISTS `venue` (
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局场馆ID，主键',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service），本地事务校验归属',
  `venue_name` VARCHAR(160) NOT NULL COMMENT '场馆名称',
  `description` VARCHAR(1000) NOT NULL DEFAULT '' COMMENT '场馆简介（选填）',
  `contact_phone` VARCHAR(20) NOT NULL COMMENT '场馆联系电话（支持手机号或座机）',
  `province` VARCHAR(64) NOT NULL COMMENT '省级行政区',
  `city` VARCHAR(64) NOT NULL COMMENT '城市',
  `district` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '区县（选填）',
  `address` VARCHAR(320) NOT NULL COMMENT '详细地址',
  `zone_id` VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai' COMMENT '场馆所在地 IANA 时区，默认 Asia/Shanghai',
  `review_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '审核状态：PENDING/APPROVED/REJECTED',
  `venue_status` VARCHAR(16) NOT NULL DEFAULT 'OFFLINE' COMMENT '运营状态：OFFLINE（未上架）/OPEN（营业中）/PAUSED（暂停营业）/FORCED_OFFLINE（平台强制下架）',
  `status_reason` VARCHAR(512) NULL COMMENT '最近一次审核驳回或强制下架原因（恢复、审核通过或重提审核时清空）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`venue_id`),
  KEY `idx_venue_merchant_created` (`merchant_id`, `created_at` DESC),
  KEY `idx_venue_public_filter` (`review_status`, `venue_status`, `city`, `district`),
  CONSTRAINT `chk_venue_review_status` CHECK (`review_status` IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT `chk_venue_status` CHECK (`venue_status` IN ('OFFLINE', 'OPEN', 'PAUSED', 'FORCED_OFFLINE'))
) ENGINE=InnoDB COMMENT='场馆基础信息、审核状态与运营状态';

CREATE TABLE IF NOT EXISTS `venue_sport_type` (
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `sport_type` VARCHAR(48) NOT NULL COMMENT '运动类型编码',
  PRIMARY KEY (`venue_id`, `sport_type`),
  KEY `idx_venue_sport_type_sport` (`sport_type`, `venue_id`),
  CONSTRAINT `chk_venue_sport_type` CHECK (`sport_type` IN ('BADMINTON', 'BASKETBALL', 'FOOTBALL', 'TENNIS', 'TABLE_TENNIS', 'SWIMMING', 'FITNESS', 'OTHER'))
) ENGINE=InnoDB COMMENT='场馆支持的运动类型多选关联表';

CREATE TABLE IF NOT EXISTS `court` (
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局场地ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service），本地事务校验场馆归属',
  `court_code` VARCHAR(48) NOT NULL COMMENT '场馆内场地编号（同场馆同运动类型下唯一）',
  `sport_type` VARCHAR(48) NOT NULL COMMENT '运动类型编码',
  `court_status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '场地状态：ACTIVE/DISABLED',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`court_id`),
  UNIQUE KEY `uk_court_venue_sport_code` (`venue_id`, `sport_type`, `court_code`),
  CONSTRAINT `chk_court_sport_type` CHECK (`sport_type` IN ('BADMINTON', 'BASKETBALL', 'FOOTBALL', 'TENNIS', 'TABLE_TENNIS', 'SWIMMING', 'FITNESS', 'OTHER')),
  CONSTRAINT `chk_court_status` CHECK (`court_status` IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB COMMENT='场馆内可预约的运动场地';

CREATE TABLE IF NOT EXISTS `business_schedule_rule` (
  `schedule_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的排期规则ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `weekday` TINYINT UNSIGNED NOT NULL COMMENT 'ISO 星期：1=周一至7=周日',
  `is_open` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1营业、0休息',
  `open_time` TIME NULL COMMENT '营业开始时间（场馆本地时间）；is_open=0 时为 NULL',
  `close_time` TIME NULL COMMENT '营业结束时间（场馆本地时间）；is_open=0 时为 NULL',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`schedule_id`),
  UNIQUE KEY `uk_schedule_venue_weekday` (`venue_id`, `weekday`),
  CONSTRAINT `chk_schedule_weekday` CHECK (`weekday` BETWEEN 1 AND 7),
  CONSTRAINT `chk_schedule_is_open` CHECK (`is_open` IN (0, 1)),
  CONSTRAINT `chk_schedule_times` CHECK ((`is_open` = 0 AND `open_time` IS NULL AND `close_time` IS NULL) OR (`is_open` = 1 AND `open_time` IS NOT NULL AND `close_time` IS NOT NULL))
) ENGINE=InnoDB COMMENT='场馆按星期的常规营业时段（改规则直接更新原行）';

CREATE TABLE IF NOT EXISTS `special_date_rule` (
  `special_rule_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的特殊日期规则ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `business_date` DATE NOT NULL COMMENT '特殊营业日期（场馆本地自然日）',
  `is_open` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1营业、0闭馆；已配置特殊日期覆盖对应星期的常规营业规则',
  `open_time` TIME NULL COMMENT '特殊营业开始时间（场馆本地时间）；is_open=0 时为 NULL',
  `close_time` TIME NULL COMMENT '特殊营业结束时间（场馆本地时间）；is_open=0 时为 NULL',
  `remark` VARCHAR(120) NOT NULL DEFAULT '' COMMENT '特殊日期说明（选填，如春节闭馆、节假日延长营业）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`special_rule_id`),
  UNIQUE KEY `uk_special_venue_date` (`venue_id`, `business_date`),
  CONSTRAINT `chk_special_is_open` CHECK (`is_open` IN (0, 1)),
  CONSTRAINT `chk_special_times` CHECK ((`is_open` = 0 AND `open_time` IS NULL AND `close_time` IS NULL) OR (`is_open` = 1 AND `open_time` IS NOT NULL AND `close_time` IS NOT NULL))
) ENGINE=InnoDB COMMENT='场馆特殊日期营业/闭馆覆盖规则';

CREATE TABLE IF NOT EXISTS `price_rule` (
  `price_rule_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的价格规则ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '本服务逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `price_scope` VARCHAR(16) NOT NULL COMMENT '价格范围：SPORT_TYPE/COURT',
  `sport_type` VARCHAR(48) NULL COMMENT 'SPORT_TYPE 价格时填运动类型编码；COURT 价格时必须 NULL',
  `court_id` BIGINT UNSIGNED NULL COMMENT 'COURT 价格时逻辑引用 sports_venue_venue_db.court.court_id（venue-service）；SPORT_TYPE 时必须 NULL',
  `calendar_scope` VARCHAR(16) NOT NULL COMMENT '日期维度：WEEKLY/SPECIAL_DATE',
  `weekday` TINYINT UNSIGNED NULL COMMENT 'WEEKLY 时 ISO 星期1..7；SPECIAL_DATE 时 NULL',
  `business_date` DATE NULL COMMENT 'SPECIAL_DATE 时场馆本地日期；WEEKLY 时 NULL',
  `start_time` TIME NOT NULL COMMENT '分时价格适用起点（场馆本地时间）',
  `end_time` TIME NOT NULL COMMENT '分时价格适用终点（场馆本地时间）',
  `amount` DECIMAL(10,2) NOT NULL COMMENT '每 60 分钟时间片的人民币价格（元）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`price_rule_id`),
  KEY `idx_price_venue_calendar` (`venue_id`, `calendar_scope`, `weekday`, `business_date`),
  CONSTRAINT `chk_price_scope` CHECK ((`price_scope` = 'SPORT_TYPE' AND `sport_type` IS NOT NULL AND `sport_type` IN ('BADMINTON', 'BASKETBALL', 'FOOTBALL', 'TENNIS', 'TABLE_TENNIS', 'SWIMMING', 'FITNESS', 'OTHER') AND `court_id` IS NULL) OR (`price_scope` = 'COURT' AND `court_id` IS NOT NULL AND `sport_type` IS NULL)),
  CONSTRAINT `chk_price_calendar` CHECK ((`calendar_scope` = 'WEEKLY' AND `weekday` IS NOT NULL AND `weekday` BETWEEN 1 AND 7 AND `business_date` IS NULL) OR (`calendar_scope` = 'SPECIAL_DATE' AND `weekday` IS NULL AND `business_date` IS NOT NULL)),
  CONSTRAINT `chk_price_amount` CHECK (`amount` >= 0.00)
) ENGINE=InnoDB COMMENT='运动项目默认价与场地专属分时价格规则（同维度重叠自动拆分合并，历史订单保留价格快照）';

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
) ENGINE=InnoDB COMMENT='商家主体、场馆、排期和价格变更的追加式审计';

CREATE TABLE IF NOT EXISTS `governance_appeal` (
  `appeal_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的申诉ID，主键',
  `target_type` VARCHAR(16) NOT NULL COMMENT '申诉目标类型：MERCHANT（商家停用申诉）/VENUE（场馆强下架申诉）',
  `target_id` BIGINT UNSIGNED NOT NULL COMMENT '申诉目标ID（merchant_id 或 venue_id）',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '所属商家ID',
  `venue_id` BIGINT UNSIGNED NULL COMMENT '关联场馆ID（target_type=VENUE 时有值）',
  `submitted_by_user_id` BIGINT UNSIGNED NOT NULL COMMENT '提交人账号ID（user_account.user_id）',
  `appeal_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '申诉状态：PENDING/APPROVED/REJECTED/CLOSED',
  `pending_target_guard` VARCHAR(48) GENERATED ALWAYS AS (CASE WHEN `appeal_status` = 'PENDING' THEN CONCAT(`target_type`, ':', `target_id`) ELSE NULL END) VIRTUAL COMMENT '待审核唯一防重列（仅PENDING状态非空）',
  `reason_snapshot` VARCHAR(512) NULL COMMENT '提交申诉时的治理原因快照',
  `appeal_content` VARCHAR(512) NOT NULL COMMENT '商家提交的整改说明与申诉正文',
  `contact_name` VARCHAR(64) NULL COMMENT '补充联系人姓名',
  `contact_phone` VARCHAR(32) NULL COMMENT '补充联系电话',
  `reviewed_by_user_id` BIGINT UNSIGNED NULL COMMENT '审核人账号ID',
  `review_reason` VARCHAR(512) NULL COMMENT '平台审核结论或自动关闭原因',
  `reviewed_at` DATETIME(3) NULL COMMENT '审核或关闭时间，按 UTC 写入',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '提交时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`appeal_id`),
  UNIQUE KEY `uk_appeal_pending_guard` (`pending_target_guard`),
  KEY `idx_appeal_merchant_created` (`merchant_id`, `created_at` DESC),
  KEY `idx_appeal_status_created` (`appeal_status`, `created_at` DESC),
  KEY `idx_appeal_target` (`target_type`, `target_id`),
  CONSTRAINT `chk_appeal_target_type` CHECK (`target_type` IN ('MERCHANT', 'VENUE')),
  CONSTRAINT `chk_appeal_target_venue` CHECK ((`target_type` = 'MERCHANT' AND `venue_id` IS NULL) OR (`target_type` = 'VENUE' AND `venue_id` IS NOT NULL)),
  CONSTRAINT `chk_appeal_status` CHECK (`appeal_status` IN ('PENDING', 'APPROVED', 'REJECTED', 'CLOSED'))
) ENGINE=InnoDB COMMENT='平台治理申诉表（统一承载商家停用申诉与场馆强下架申诉）';
