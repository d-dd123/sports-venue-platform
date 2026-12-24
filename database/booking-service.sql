CREATE DATABASE IF NOT EXISTS `sports_venue_booking_db`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `sports_venue_booking_db`;

CREATE TABLE IF NOT EXISTS `booking` (
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局预约ID，主键',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service），由用户服务接口认证/校验',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service），通过场馆接口校验',
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service），通过场馆接口校验',
  `merchant_id_snapshot` BIGINT UNSIGNED NOT NULL COMMENT '创建时商家主体快照；逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service）',
  `venue_name_snapshot` VARCHAR(160) NOT NULL COMMENT '创建时场馆名称快照，仅用于历史展示',
  `court_code_snapshot` VARCHAR(48) NOT NULL COMMENT '创建时场地编号快照，仅用于历史展示',
  `sport_type_snapshot` VARCHAR(48) NOT NULL COMMENT '创建时运动类型编码快照，仅用于历史展示',
  `business_date` DATE NOT NULL COMMENT '营业日，按场馆所在地自然日；跨午夜归开始日',
  `venue_zone_id` VARCHAR(64) NOT NULL COMMENT '场馆 IANA 时区快照',
  `slot_count` SMALLINT UNSIGNED NOT NULL COMMENT '本预约连续60分钟片数量',
  `quoted_total_amount` DECIMAL(12,2) NOT NULL COMMENT '预约报价合计（仅支持人民币 CNY）；交易权威金额以 sports_venue_order_db.orders.total_amount 为准',
  `hold_expires_at` DATETIME(3) NOT NULL COMMENT '占用期望截止时间，UTC；不得仅凭到期时间释放数据库占用',
  `cancel_deadline_at` DATETIME(3) NULL COMMENT '支付后可免费取消的截止时间，按场馆当地时间提前2小时计算并转为UTC存储',
  `order_id` BIGINT UNSIGNED NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service）；跨服务接口/消息校验',
  `booking_status` VARCHAR(24) NOT NULL DEFAULT 'CREATING' COMMENT '预约状态：CREATING/ORDER_PENDING/PENDING_PAYMENT/CONFIRMING/CONFIRMED/CANCEL_PENDING/RELEASING/CANCELLED/EXPIRED/CREATE_FAILED',
  `active_unpaid_user_guard` BIGINT UNSIGNED GENERATED ALWAYS AS (CASE WHEN `booking_status` IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT') THEN `user_id` ELSE NULL END) VIRTUAL COMMENT '单用户活跃未支付预约并发唯一守卫（仅CREATING/ORDER_PENDING/PENDING_PAYMENT非空）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号；状态转换同时使用条件更新',
  PRIMARY KEY (`booking_id`),
  UNIQUE KEY `uk_booking_order_id` (`order_id`),
  UNIQUE KEY `uk_booking_active_unpaid_user` (`active_unpaid_user_guard`),
  KEY `idx_booking_user_created` (`user_id`, `created_at` DESC, `booking_id` DESC),
  KEY `idx_booking_status_expires` (`booking_status`, `hold_expires_at`),
  KEY `idx_booking_status_updated` (`booking_status`, `updated_at`),
  CONSTRAINT `chk_booking_slot_count` CHECK (`slot_count` > 0),
  CONSTRAINT `chk_booking_amount` CHECK (`quoted_total_amount` >= 0.00),
  CONSTRAINT `chk_booking_status` CHECK (`booking_status` IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT', 'CONFIRMING', 'CONFIRMED', 'CANCEL_PENDING', 'RELEASING', 'CANCELLED', 'EXPIRED', 'CREATE_FAILED'))
) ENGINE=InnoDB COMMENT='预约状态与时间片占用的权威记录；订单状态由 order-service 管理';

CREATE TABLE IF NOT EXISTS `booking_slot` (
  `booking_slot_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局预约片ID，主键',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service），本服务事务校验',
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service）',
  `slot_start_at_utc` DATETIME NOT NULL COMMENT '预约片起始时刻，UTC；固定60分钟时间片，结束时间由起点加1小时计算；营业日与时区见 booking 主表',
  `unit_amount` DECIMAL(12,2) NOT NULL COMMENT '本预约片报价（人民币 CNY，精确到分）；不替代订单价格快照',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  PRIMARY KEY (`booking_slot_id`),
  UNIQUE KEY `uk_booking_slot_start` (`booking_id`, `slot_start_at_utc`),
  CONSTRAINT `chk_booking_slot_amount` CHECK (`unit_amount` >= 0.00),
  CONSTRAINT `chk_booking_slot_start_precision` CHECK (SECOND(`slot_start_at_utc`) = 0)
) ENGINE=InnoDB COMMENT='一次预约中的连续60分钟时间片明细及创建时逐片报价（仅支持人民币 CNY）';

CREATE TABLE IF NOT EXISTS `occupancy_slot` (
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service）；作为60分钟时间片占用主键组成部分',
  `slot_start_at_utc` DATETIME NOT NULL COMMENT 'UTC 60分钟时间片起始时刻；与 court_id 共同唯一防重',
  `business_date` DATE NOT NULL COMMENT '此占用时间片归属的场馆营业日',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '占用预约ID；逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）',
  `occupancy_status` VARCHAR(16) NOT NULL DEFAULT 'HELD' COMMENT '占用状态：HELD/CONFIRMED/RELEASING；取消预约或超时关闭后直接删除占用记录，无记录即空闲',
  `hold_expires_at` DATETIME(3) NULL COMMENT '预期支付截止时间，UTC；不是数据库占用自动释放依据',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '首次建行时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '状态更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '条件更新并发版本号',
  PRIMARY KEY (`court_id`, `slot_start_at_utc`),
  KEY `idx_occupancy_booking_status` (`booking_id`, `occupancy_status`),
  CONSTRAINT `chk_occupancy_status` CHECK (`occupancy_status` IN ('HELD', 'CONFIRMED', 'RELEASING')),
  CONSTRAINT `chk_occupancy_slot_precision` CHECK (SECOND(`slot_start_at_utc`) = 0)
) ENGINE=InnoDB COMMENT='场地60分钟时间片占用；主键阻止重复预约，无记录代表空闲';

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
  KEY `idx_booking_idem_booking_status` (`booking_id`, `operation_status`),
  CONSTRAINT `chk_booking_idempotency_status` CHECK (`operation_status` IN ('PROCESSING', 'SUCCEEDED', 'FAILED', 'COMPENSATING'))
) ENGINE=InnoDB COMMENT='预约提交幂等结果；同键异请求由 booking-service 拒绝';

CREATE TABLE IF NOT EXISTS `booking_compensation_task` (
  `task_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局补偿任务ID，主键',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）',
  `order_id` BIGINT UNSIGNED NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service）',
  `task_type` VARCHAR(32) NOT NULL COMMENT '任务类型：RECONCILE_ORDER_PENDING/RECONCILE_PENDING_PAYMENT/RECONCILE_CONFIRMING/RECONCILE_RELEASING/RECONCILE_CANCEL_PENDING',
  `source_event_id` VARCHAR(64) NOT NULL COMMENT '触发事件ID；内部任务使用确定性非空任务来源标识',
  `task_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '任务状态：PENDING/RETRYING/DONE/DEAD',
  `attempt_count` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已尝试次数',
  `next_attempt_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '下次尝试时间，UTC',
  `last_error_code` VARCHAR(64) NULL COMMENT '最近失败错误码，不存敏感凭证',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  PRIMARY KEY (`task_id`),
  UNIQUE KEY `uk_booking_compensation_dedupe` (`task_type`, `booking_id`, `source_event_id`),
  KEY `idx_comp_task_status_next` (`task_status`, `next_attempt_at`, `task_id`),
  CONSTRAINT `chk_booking_compensation_type` CHECK (`task_type` IN ('RECONCILE_ORDER_PENDING', 'RECONCILE_PENDING_PAYMENT', 'RECONCILE_CONFIRMING', 'RECONCILE_RELEASING', 'RECONCILE_CANCEL_PENDING')),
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
