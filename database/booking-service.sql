CREATE DATABASE IF NOT EXISTS `sports_venue_booking_db`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `sports_venue_booking_db`;

CREATE TABLE IF NOT EXISTS `booking` (
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局预约ID，主键',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service），由用户服务接口认证/校验',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service），通过场馆接口校验',
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service），通过场馆接口校验',
  `merchant_id_snapshot` BIGINT UNSIGNED NOT NULL COMMENT '创建时商家主体快照；逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service）',
  `business_date` DATE NOT NULL COMMENT '营业日，按场馆所在地自然日；跨午夜归开始日',
  `venue_zone_id` VARCHAR(64) NOT NULL COMMENT '场馆 IANA 时区快照',
  `schedule_revision` BIGINT UNSIGNED NOT NULL COMMENT '预约创建时场馆排期规则版本',
  `pricing_revision` BIGINT UNSIGNED NOT NULL COMMENT '预约报价时场馆价格规则版本',
  `slot_count` SMALLINT UNSIGNED NOT NULL COMMENT '本预约连续60分钟片数量',
  `quoted_total_amount` DECIMAL(12,2) NOT NULL COMMENT '预约报价合计；交易权威金额以 sports_venue_order_db.orders.total_amount 为准',
  `currency` CHAR(3) NOT NULL DEFAULT 'CNY' COMMENT '币种，v1.0 固定 CNY',
  `hold_expires_at` DATETIME(3) NOT NULL COMMENT '占用期望截止时间，UTC；不得仅凭到期时间释放数据库占用',
  `order_id` BIGINT UNSIGNED NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service）；跨服务接口/消息校验',
  `booking_status` VARCHAR(24) NOT NULL DEFAULT 'CREATING' COMMENT '预约状态：CREATING/ORDER_PENDING/PENDING_PAYMENT/CONFIRMING/CONFIRMED/RELEASING/CANCELLED/EXPIRED/CREATE_FAILED',
  `created_by_user_id` BIGINT UNSIGNED NOT NULL COMMENT '发起账号；逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号；状态转换同时使用条件更新',
  PRIMARY KEY (`booking_id`),
  UNIQUE KEY `uk_booking_order_id` (`order_id`),
  CONSTRAINT `chk_booking_slot_count` CHECK (`slot_count` > 0),
  CONSTRAINT `chk_booking_amount` CHECK (`quoted_total_amount` >= 0.00 AND `currency` = 'CNY'),
  CONSTRAINT `chk_booking_status` CHECK (`booking_status` IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT', 'CONFIRMING', 'CONFIRMED', 'RELEASING', 'CANCELLED', 'EXPIRED', 'CREATE_FAILED'))
) ENGINE=InnoDB COMMENT='预约状态与时间片占用的权威记录；订单状态由 order-service 管理';

CREATE TABLE IF NOT EXISTS `booking_slot` (
  `booking_slot_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局预约片ID，主键',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service），本服务事务校验',
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service）',
  `business_date` DATE NOT NULL COMMENT '场馆当地营业日',
  `slot_start_at_utc` DATETIME(3) NOT NULL COMMENT '预约片起始时刻，UTC',
  `slot_end_at_utc` DATETIME(3) NOT NULL COMMENT '预约片结束时刻，UTC；v1.0 与起点相差60分钟',
  `local_start_minute` SMALLINT UNSIGNED NOT NULL COMMENT '场馆当地分钟轴起点，0..1439',
  `venue_zone_id` VARCHAR(64) NOT NULL COMMENT '场馆 IANA 时区快照',
  `utc_offset_minutes` SMALLINT NOT NULL COMMENT '起始时刻当地 UTC 偏移分钟快照',
  `schedule_revision` BIGINT UNSIGNED NOT NULL COMMENT '适用排期版本',
  `pricing_revision` BIGINT UNSIGNED NOT NULL COMMENT '适用价格版本',
  `price_rule_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.price_rule.price_rule_id（venue-service）',
  `price_rule_version` INT UNSIGNED NOT NULL COMMENT '适用价格规则版本号',
  `unit_amount` DECIMAL(12,2) NOT NULL COMMENT '本预约片报价，人民币精确到分；不替代订单价格快照',
  `currency` CHAR(3) NOT NULL DEFAULT 'CNY' COMMENT '币种，v1.0 固定 CNY',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  PRIMARY KEY (`booking_slot_id`),
  UNIQUE KEY `uk_booking_slot_start` (`booking_id`, `slot_start_at_utc`),
  CONSTRAINT `chk_booking_slot_period` CHECK (`slot_end_at_utc` > `slot_start_at_utc` AND TIMESTAMPDIFF(MINUTE, `slot_start_at_utc`, `slot_end_at_utc`) = 60),
  CONSTRAINT `chk_booking_slot_local_minute` CHECK (`local_start_minute` < 1440),
  CONSTRAINT `chk_booking_slot_amount` CHECK (`unit_amount` >= 0.00 AND `currency` = 'CNY')
) ENGINE=InnoDB COMMENT='一次预约中的连续60分钟明细及创建时逐片报价';

CREATE TABLE IF NOT EXISTS `occupancy_minute` (
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service）；作为时间单元主键组成部分',
  `minute_start_at_utc` DATETIME NOT NULL COMMENT 'UTC整分钟起点；与 court_id 共同唯一，覆盖所有重叠区间',
  `business_date` DATE NOT NULL COMMENT '此占用分钟归属的场馆营业日',
  `booking_id` BIGINT UNSIGNED NULL COMMENT '占用预约；非空时逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）',
  `occupancy_status` VARCHAR(16) NOT NULL DEFAULT 'FREE' COMMENT '占用状态：FREE/HELD/CONFIRMED/RELEASING',
  `hold_expires_at` DATETIME(3) NULL COMMENT '预期支付截止时间，UTC；不是数据库占用自动释放依据',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次建行时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '状态更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '条件更新并发版本号',
  PRIMARY KEY (`court_id`, `minute_start_at_utc`),
  CONSTRAINT `chk_occupancy_status` CHECK (`occupancy_status` IN ('FREE', 'HELD', 'CONFIRMED', 'RELEASING')),
  CONSTRAINT `chk_occupancy_owner` CHECK ((`occupancy_status` = 'FREE' AND `booking_id` IS NULL AND `hold_expires_at` IS NULL) OR (`occupancy_status` <> 'FREE' AND `booking_id` IS NOT NULL)),
  CONSTRAINT `chk_occupancy_minute_precision` CHECK (SECOND(`minute_start_at_utc`) = 0)
) ENGINE=InnoDB COMMENT='场地UTC分钟原子占用；主键阻止任意不同起点的重叠预约';

CREATE TABLE IF NOT EXISTS `booking_idempotency` (
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `idempotency_key` VARCHAR(128) NOT NULL COMMENT '客户端预约请求幂等标识',
  `request_hash` BINARY(32) NOT NULL COMMENT '规范化请求内容 SHA-256 摘要',
  `booking_id` BIGINT UNSIGNED NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）',
  `operation_status` VARCHAR(16) NOT NULL DEFAULT 'PROCESSING' COMMENT '幂等处理状态：PROCESSING/SUCCEEDED/FAILED/COMPENSATING',
  `result_code` VARCHAR(48) NULL COMMENT '首次请求结果编码',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  `expires_at` DATETIME(3) NOT NULL COMMENT '通常为创建后24小时；待补偿记录不得清理',
  PRIMARY KEY (`user_id`, `idempotency_key`),
  CONSTRAINT `chk_booking_idempotency_status` CHECK (`operation_status` IN ('PROCESSING', 'SUCCEEDED', 'FAILED', 'COMPENSATING'))
) ENGINE=InnoDB COMMENT='预约提交幂等结果；同键异请求由 booking-service 拒绝';

CREATE TABLE IF NOT EXISTS `booking_scope_fence` (
  `fence_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局栅栏记录ID，主键',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `change_id` VARCHAR(64) NOT NULL COMMENT '场馆规则变更幂等标识',
  `active_venue_guard` BIGINT UNSIGNED NULL COMMENT 'PREPARING 时等于 venue_id，用唯一约束互斥同场馆预约/规则变更',
  `fence_status` VARCHAR(16) NOT NULL DEFAULT 'PREPARING' COMMENT '栅栏状态：PREPARING/COMMITTED/ABORTED',
  `candidate_schedule_revision` BIGINT UNSIGNED NULL COMMENT '候选排期版本',
  `candidate_pricing_revision` BIGINT UNSIGNED NULL COMMENT '候选价格版本',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  PRIMARY KEY (`fence_id`),
  UNIQUE KEY `uk_booking_fence_change` (`change_id`),
  UNIQUE KEY `uk_booking_fence_active_venue` (`active_venue_guard`),
  CONSTRAINT `chk_booking_fence_status` CHECK (`fence_status` IN ('PREPARING', 'COMMITTED', 'ABORTED')),
  CONSTRAINT `chk_booking_fence_guard` CHECK ((`fence_status` = 'PREPARING' AND `active_venue_guard` IS NOT NULL AND `active_venue_guard` = `venue_id`) OR (`fence_status` IN ('COMMITTED', 'ABORTED') AND `active_venue_guard` IS NULL))
) ENGINE=InnoDB COMMENT='按场馆范围串行化规则变更和预约创建，保留已完成栅栏记录';

CREATE TABLE IF NOT EXISTS `booking_compensation_task` (
  `task_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局补偿任务ID，主键',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）',
  `order_id` BIGINT UNSIGNED NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service）',
  `task_type` VARCHAR(24) NOT NULL COMMENT '任务类型：RELEASE_HOLD/CONFIRM_PAID/RELEASE_CLOSED',
  `source_event_id` VARCHAR(64) NOT NULL COMMENT '触发事件ID；内部任务使用确定性非空任务来源标识',
  `task_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '任务状态：PENDING/RETRYING/DONE/DEAD',
  `attempt_count` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已尝试次数',
  `next_attempt_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下次尝试时间，UTC',
  `last_error_code` VARCHAR(64) NULL COMMENT '最近失败错误码，不存敏感凭证',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  PRIMARY KEY (`task_id`),
  UNIQUE KEY `uk_booking_compensation_dedupe` (`task_type`, `booking_id`, `source_event_id`),
  CONSTRAINT `chk_booking_compensation_type` CHECK (`task_type` IN ('RELEASE_HOLD', 'CONFIRM_PAID', 'RELEASE_CLOSED')),
  CONSTRAINT `chk_booking_compensation_status` CHECK (`task_status` IN ('PENDING', 'RETRYING', 'DONE', 'DEAD'))
) ENGINE=InnoDB COMMENT='预约确认/释放恢复任务；不能替代预约或订单状态';

CREATE TABLE IF NOT EXISTS `message_outbox` (
  `event_id` VARCHAR(64) NOT NULL COMMENT '全局唯一事件ID，主键及消费幂等键',
  `aggregate_type` VARCHAR(48) NOT NULL COMMENT '聚合类型',
  `aggregate_id` VARCHAR(96) NOT NULL COMMENT '聚合ID文本',
  `event_type` VARCHAR(64) NOT NULL COMMENT '事件类型',
  `aggregate_version` BIGINT UNSIGNED NOT NULL COMMENT '聚合版本',
  `payload` JSON NOT NULL COMMENT '事件负载，不包含密码或凭证',
  `occurred_at` DATETIME(3) NOT NULL COMMENT '业务事件发生时间，UTC',
  `deliver_after` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '允许开始投递时间，UTC',
  `publish_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '投递状态：PENDING/SENDING/SENT/RETRY/DEAD',
  `attempt_count` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '投递尝试次数',
  `next_attempt_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下次重试时间，UTC',
  `last_error` VARCHAR(512) NULL COMMENT '最近投递错误摘要',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  PRIMARY KEY (`event_id`),
  CONSTRAINT `chk_booking_outbox_status` CHECK (`publish_status` IN ('PENDING', 'SENDING', 'SENT', 'RETRY', 'DEAD'))
) ENGINE=InnoDB COMMENT='booking-service 本地事务可靠事件发件箱';

CREATE TABLE IF NOT EXISTS `message_inbox` (
  `consumer_name` VARCHAR(96) NOT NULL COMMENT '消费者唯一名称',
  `event_id` VARCHAR(64) NOT NULL COMMENT '来源事件ID；逻辑引用源服务的 message_outbox.event_id（order-service 或 booking-service），不建立跨服务外键',
  `event_type` VARCHAR(64) NOT NULL COMMENT '事件类型',
  `process_status` VARCHAR(16) NOT NULL DEFAULT 'PROCESSING' COMMENT '消费状态：PROCESSING/DONE/RETRY',
  `received_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '接收时间，UTC',
  `processed_at` DATETIME(3) NULL COMMENT '完成时间，UTC',
  `last_error` VARCHAR(512) NULL COMMENT '最近处理错误摘要',
  PRIMARY KEY (`consumer_name`, `event_id`),
  CONSTRAINT `chk_booking_inbox_status` CHECK (`process_status` IN ('PROCESSING', 'DONE', 'RETRY'))
) ENGINE=InnoDB COMMENT='booking-service 消费幂等收件箱';
