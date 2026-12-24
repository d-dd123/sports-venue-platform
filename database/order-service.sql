CREATE DATABASE IF NOT EXISTS `sports_venue_order_db`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `sports_venue_order_db`;

CREATE TABLE IF NOT EXISTS `orders` (
  `order_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局订单ID，主键',
  `order_no` VARCHAR(40) NOT NULL COMMENT '对用户展示的订单编号',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）；本字段唯一保证一次预约最多一单',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_user_db.user_account.user_id（user-service）',
  `venue_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.venue.venue_id（venue-service）',
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service）',
  `merchant_id_snapshot` BIGINT UNSIGNED NOT NULL COMMENT '建单时场馆经营主体快照；逻辑引用 sports_venue_venue_db.merchant.merchant_id（venue-service），不可随转让回写',
  `venue_name_snapshot` VARCHAR(160) NOT NULL COMMENT '建单时场馆名称快照，仅用于历史展示',
  `court_code_snapshot` VARCHAR(48) NOT NULL COMMENT '建单时场地编号快照，仅用于历史展示',
  `sport_type_snapshot` VARCHAR(48) NOT NULL COMMENT '建单时运动类型编码快照，仅用于历史展示',
  `business_date` DATE NOT NULL COMMENT '场馆当地营业日快照',
  `venue_zone_id` VARCHAR(64) NOT NULL COMMENT '场馆 IANA 时区快照',
  `slot_count` SMALLINT UNSIGNED NOT NULL COMMENT '本订单连续60分钟片数量',
  `payment_deadline` DATETIME(3) NOT NULL COMMENT '创建时间加15分钟的支付截止时刻，UTC；到期时刻不允许支付成功',
  `total_amount` DECIMAL(12,2) NOT NULL COMMENT '订单历史交易总额，权威金额（仅支持人民币 CNY）；须等于所有逐片快照之和',
  `order_status` VARCHAR(20) NOT NULL DEFAULT 'PENDING_PAYMENT' COMMENT '订单权威状态：PENDING_PAYMENT/PAID/CLOSED',
  `refund_status` VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT '退款状态：NONE/REFUNDING/REFUNDED/FAILED',
  `refunded_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '已退款金额（人民币 CNY，精确到分）',
  `close_reason` VARCHAR(16) NULL COMMENT '关闭原因：USER_CANCEL/TIMEOUT；非 CLOSED 必须为空',
  `paid_at` DATETIME(3) NULL COMMENT '成功支付时间，UTC',
  `refunded_at` DATETIME(3) NULL COMMENT '退款完成时间，UTC',
  `closed_at` DATETIME(3) NULL COMMENT '订单关闭时间，UTC',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '订单创建时间，UTC；建单事务以此确定支付截止时间',
  `updated_by_type` VARCHAR(16) NOT NULL DEFAULT 'SYSTEM' COMMENT '最近操作主体类型：USER/ADMIN/SYSTEM',
  `updated_by_id` BIGINT UNSIGNED NULL COMMENT '最近操作主体ID；USER/ADMIN 时逻辑引用 sports_venue_user_db.user_account.user_id（user-service），SYSTEM 时为空',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本；支付/关单使用同订单行事务裁决',
  PRIMARY KEY (`order_id`),
  UNIQUE KEY `uk_orders_order_no` (`order_no`),
  UNIQUE KEY `uk_orders_booking_id` (`booking_id`),
  KEY `idx_orders_status_deadline` (`order_status`, `payment_deadline`, `order_id`),
  KEY `idx_orders_user_created` (`user_id`, `created_at` DESC, `order_id` DESC),
  KEY `idx_orders_merchant_created` (`merchant_id_snapshot`, `created_at` DESC, `order_id` DESC),
  KEY `idx_orders_created` (`created_at` DESC, `order_id` DESC),
  CONSTRAINT `chk_orders_slot_count` CHECK (`slot_count` > 0),
  CONSTRAINT `chk_orders_amount` CHECK (`total_amount` >= 0.00),
  CONSTRAINT `chk_orders_status` CHECK (`order_status` IN ('PENDING_PAYMENT', 'PAID', 'CLOSED')),
  CONSTRAINT `chk_orders_refund_status` CHECK (`refund_status` IN ('NONE', 'REFUNDING', 'REFUNDED', 'FAILED')),
  CONSTRAINT `chk_orders_refund_consistency` CHECK ((`refund_status` = 'NONE' AND `refunded_amount` = 0.00 AND `refunded_at` IS NULL) OR (`refund_status` = 'REFUNDED' AND `order_status` = 'PAID' AND `refunded_amount` = `total_amount` AND `refunded_at` IS NOT NULL) OR (`refund_status` IN ('REFUNDING', 'FAILED') AND `order_status` = 'PAID' AND `refunded_amount` = 0.00 AND `refunded_at` IS NULL)),
  CONSTRAINT `chk_orders_close_reason` CHECK ((`order_status` = 'CLOSED' AND `close_reason` IS NOT NULL AND `close_reason` IN ('USER_CANCEL', 'TIMEOUT') AND `closed_at` IS NOT NULL AND `paid_at` IS NULL) OR (`order_status` = 'PAID' AND `close_reason` IS NULL AND `paid_at` IS NOT NULL AND `closed_at` IS NULL) OR (`order_status` = 'PENDING_PAYMENT' AND `close_reason` IS NULL AND `paid_at` IS NULL AND `closed_at` IS NULL)),
  CONSTRAINT `chk_orders_deadline` CHECK (`payment_deadline` > `created_at`),
  CONSTRAINT `chk_orders_updated_actor` CHECK ((`updated_by_type` = 'SYSTEM' AND `updated_by_id` IS NULL) OR (`updated_by_type` IN ('USER', 'ADMIN') AND `updated_by_id` IS NOT NULL))
) ENGINE=InnoDB COMMENT='订单状态、支付截止、商家归属快照的唯一权威';

CREATE TABLE IF NOT EXISTS `order_price_snapshot` (
  `snapshot_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局价格快照ID，主键',
  `order_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service），本地事务校验',
  `booking_slot_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking_slot.booking_slot_id（booking-service）',
  `court_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_venue_db.court.court_id（venue-service）',
  `slot_start_at_utc` DATETIME NOT NULL COMMENT '该60分钟片起点，UTC；固定60分钟时间片，结束时间由起点加1小时计算；营业日与时区见 orders 主表',
  `unit_amount` DECIMAL(12,2) NOT NULL COMMENT '单片历史交易金额（仅支持人民币 CNY，精确到分）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '快照创建时间，按 UTC 写入',
  PRIMARY KEY (`snapshot_id`),
  UNIQUE KEY `uk_order_snapshot_slot_start` (`order_id`, `slot_start_at_utc`),
  CONSTRAINT `chk_order_snapshot_start_precision` CHECK (SECOND(`slot_start_at_utc`) = 0),
  CONSTRAINT `chk_order_snapshot_amount` CHECK (`unit_amount` >= 0.00)
) ENGINE=InnoDB COMMENT='不可变逐片交易金额快照；价格修改不得改变该表或订单总额';

CREATE TABLE IF NOT EXISTS `payment_record` (
  `payment_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局支付尝试ID，主键',
  `order_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service），本地事务校验',
  `payment_request_key` VARCHAR(128) NOT NULL COMMENT '本订单内支付幂等请求标识',
  `amount` DECIMAL(12,2) NOT NULL COMMENT '本次支付尝试金额（仅支持人民币 CNY，精确到分）',
  `payment_status` VARCHAR(16) NOT NULL COMMENT '尝试结果：SUCCEEDED/REJECTED/LATE',
  `successful_order_guard` BIGINT UNSIGNED NULL COMMENT '成功时必须等于 sports_venue_order_db.orders.order_id（order-service）；唯一约束保证每单最多一条成功记录',
  `requested_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '支付请求时间，UTC',
  `completed_at` DATETIME(3) NULL COMMENT '支付尝试完成时间，UTC',
  `failure_code` VARCHAR(64) NULL COMMENT 'REJECTED/LATE 原因编码；成功时为空',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  PRIMARY KEY (`payment_id`),
  UNIQUE KEY `uk_payment_order_request` (`order_id`, `payment_request_key`),
  UNIQUE KEY `uk_payment_success_guard` (`successful_order_guard`),
  CONSTRAINT `chk_payment_amount` CHECK (`amount` >= 0.00),
  CONSTRAINT `chk_payment_status_guard` CHECK ((`payment_status` = 'SUCCEEDED' AND `successful_order_guard` IS NOT NULL AND `successful_order_guard` = `order_id` AND `completed_at` IS NOT NULL AND `failure_code` IS NULL) OR (`payment_status` IN ('REJECTED', 'LATE') AND `successful_order_guard` IS NULL AND `completed_at` IS NOT NULL AND `failure_code` IS NOT NULL))
) ENGINE=InnoDB COMMENT='每次支付请求留痕；唯一 nullable guard 与订单事务共同保证成功支付唯一';

CREATE TABLE IF NOT EXISTS `refund_record` (
  `refund_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的全局退款记录ID，主键',
  `refund_no` VARCHAR(40) NOT NULL COMMENT '退款单号',
  `order_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_order_db.orders.order_id（order-service），本地事务校验',
  `booking_id` BIGINT UNSIGNED NOT NULL COMMENT '逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）',
  `payment_id` BIGINT UNSIGNED NOT NULL COMMENT '原支付成功记录ID；逻辑引用 sports_venue_order_db.payment_record.payment_id（order-service）',
  `refund_request_key` VARCHAR(128) NOT NULL COMMENT '本订单内退款幂等请求标识',
  `refund_channel` VARCHAR(32) NOT NULL DEFAULT 'ORIGINAL_SIMULATED' COMMENT '退款渠道：ORIGINAL_SIMULATED（原支付渠道模拟退款）',
  `amount` DECIMAL(12,2) NOT NULL COMMENT '本次退款金额（人民币 CNY，精确到分）',
  `refund_status` VARCHAR(16) NOT NULL COMMENT '退款结果：SUCCEEDED/FAILED',
  `successful_order_guard` BIGINT UNSIGNED NULL COMMENT '成功时必须等于 orders.order_id；唯一约束保证每单最多一条成功退款记录',
  `reason` VARCHAR(128) NULL COMMENT '退款原因说明',
  `requested_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '退款请求时间，UTC',
  `completed_at` DATETIME(3) NULL COMMENT '退款完成时间，UTC',
  `failure_code` VARCHAR(64) NULL COMMENT '失败原因编码；成功时为空',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  PRIMARY KEY (`refund_id`),
  UNIQUE KEY `uk_refund_no` (`refund_no`),
  UNIQUE KEY `uk_refund_order_request` (`order_id`, `refund_request_key`),
  UNIQUE KEY `uk_refund_success_guard` (`successful_order_guard`),
  CONSTRAINT `chk_refund_amount` CHECK (`amount` >= 0.00),
  CONSTRAINT `chk_refund_status_guard` CHECK ((`refund_status` = 'SUCCEEDED' AND `successful_order_guard` IS NOT NULL AND `successful_order_guard` = `order_id` AND `completed_at` IS NOT NULL AND `failure_code` IS NULL) OR (`refund_status` = 'FAILED' AND `successful_order_guard` IS NULL AND `completed_at` IS NOT NULL AND `failure_code` IS NOT NULL))
) ENGINE=InnoDB COMMENT='支付后取消退款记录；唯一 nullable guard 与订单事务共同保证全额退款不重复';

CREATE TABLE IF NOT EXISTS `order_idempotency` (
  `scope_type` VARCHAR(16) NOT NULL COMMENT '操作作用域：CREATE/PAY/CANCEL/REFUND',
  `scope_id` BIGINT UNSIGNED NOT NULL COMMENT 'CREATE 逻辑引用 sports_venue_booking_db.booking.booking_id（booking-service）；PAY/CANCEL/REFUND 逻辑引用 sports_venue_order_db.orders.order_id（order-service）',
  `idempotency_key` VARCHAR(128) NOT NULL COMMENT '调用方幂等请求标识',
  `request_hash` BINARY(32) NOT NULL COMMENT '规范化请求内容 SHA-256 摘要；同键不同摘要拒绝',
  `operation_status` VARCHAR(16) NOT NULL DEFAULT 'PROCESSING' COMMENT '处理状态：PROCESSING/SUCCEEDED/FAILED',
  `result_ref_id` BIGINT UNSIGNED NULL COMMENT '结果订单/支付/退款记录ID；分别逻辑引用 orders/payment_record/refund_record（order-service）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `expires_at` DATETIME(3) NOT NULL COMMENT '幂等结果保留截止时间；处理中记录不得清理',
  PRIMARY KEY (`scope_type`, `scope_id`, `idempotency_key`),
  CONSTRAINT `chk_order_idem_scope` CHECK (`scope_type` IN ('CREATE', 'PAY', 'CANCEL', 'REFUND')),
  CONSTRAINT `chk_order_idem_status` CHECK (`operation_status` IN ('PROCESSING', 'SUCCEEDED', 'FAILED'))
) ENGINE=InnoDB COMMENT='订单创建、支付、未支付取消与退款请求幂等记录';

CREATE TABLE IF NOT EXISTS `message_outbox` (
  `event_id` VARCHAR(64) NOT NULL COMMENT '全局唯一事件ID，主键及消费幂等键',
  `aggregate_type` VARCHAR(48) NOT NULL COMMENT '聚合类型',
  `aggregate_id` VARCHAR(96) NOT NULL COMMENT '聚合ID文本',
  `event_type` VARCHAR(64) NOT NULL COMMENT '事件类型，例如 OrderPaid/OrderClosed',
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
  KEY `idx_outbox_status_next` (`publish_status`, `next_attempt_at`, `deliver_after`, `created_at`),
  CONSTRAINT `chk_order_outbox_status` CHECK (`publish_status` IN ('PENDING', 'SENDING', 'SENT', 'RETRY', 'DEAD'))
) ENGINE=InnoDB COMMENT='order-service 本地事务可靠事件发件箱';

CREATE TABLE IF NOT EXISTS `message_inbox` (
  `consumer_name` VARCHAR(96) NOT NULL COMMENT '消费者唯一名称',
  `event_id` VARCHAR(64) NOT NULL COMMENT '来源事件ID；逻辑引用源服务的 message_outbox.event_id（booking-service 或 order-service），不建立跨服务外键',
  `event_type` VARCHAR(64) NOT NULL COMMENT '事件类型',
  `process_status` VARCHAR(16) NOT NULL DEFAULT 'PROCESSING' COMMENT '消费状态：PROCESSING/DONE/RETRY',
  `received_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '接收时间，UTC',
  `processed_at` DATETIME(3) NULL COMMENT '完成时间，UTC',
  `last_error` VARCHAR(512) NULL COMMENT '最近处理错误摘要',
  PRIMARY KEY (`consumer_name`, `event_id`),
  CONSTRAINT `chk_order_inbox_status` CHECK (`process_status` IN ('PROCESSING', 'DONE', 'RETRY'))
) ENGINE=InnoDB COMMENT='order-service 消费幂等收件箱';
