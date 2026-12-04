-- 增量脚本：支付后取消预约与全额退款功能（请在本地 MySQL 执行一次；若已应用部分变更请按需核对前置状态）

USE `sports_venue_booking_db`;

ALTER TABLE `booking`
  ADD COLUMN `cancel_deadline_at` DATETIME(3) NULL COMMENT '支付后可免费取消的截止时间，按场馆当地时间提前2小时计算并转为UTC存储' AFTER `hold_expires_at`,
  DROP CHECK `chk_booking_status`,
  MODIFY COLUMN `booking_status` VARCHAR(24) NOT NULL DEFAULT 'CREATING' COMMENT '预约状态：CREATING/ORDER_PENDING/PENDING_PAYMENT/CONFIRMING/CONFIRMED/CANCEL_PENDING/RELEASING/CANCELLED/EXPIRED/CREATE_FAILED',
  ADD CONSTRAINT `chk_booking_status`
    CHECK (`booking_status` IN (
      'CREATING',
      'ORDER_PENDING',
      'PENDING_PAYMENT',
      'CONFIRMING',
      'CONFIRMED',
      'CANCEL_PENDING',
      'RELEASING',
      'CANCELLED',
      'EXPIRED',
      'CREATE_FAILED'
    ));

-- 为历史预约回填可取消截止时间（按首个时间片前推 2 小时）
UPDATE `booking` b
JOIN (
  SELECT `booking_id`, MIN(`slot_start_at_utc`) AS `first_slot_start_utc`
  FROM `booking_slot`
  GROUP BY `booking_id`
) s ON s.`booking_id` = b.`booking_id`
SET b.`cancel_deadline_at` = DATE_SUB(s.`first_slot_start_utc`, INTERVAL 2 HOUR)
WHERE b.`cancel_deadline_at` IS NULL;

ALTER TABLE `booking_compensation_task`
  DROP CHECK `chk_booking_compensation_type`,
  MODIFY COLUMN `task_type` VARCHAR(32) NOT NULL COMMENT '任务类型：RECONCILE_ORDER_PENDING/RECONCILE_PENDING_PAYMENT/RECONCILE_CONFIRMING/RECONCILE_RELEASING/RECONCILE_CANCEL_PENDING',
  ADD CONSTRAINT `chk_booking_compensation_type`
    CHECK (`task_type` IN (
      'RECONCILE_ORDER_PENDING',
      'RECONCILE_PENDING_PAYMENT',
      'RECONCILE_CONFIRMING',
      'RECONCILE_RELEASING',
      'RECONCILE_CANCEL_PENDING'
    ));

USE `sports_venue_order_db`;

ALTER TABLE `orders`
  ADD COLUMN `refund_status` VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT '退款状态：NONE/REFUNDING/REFUNDED/FAILED' AFTER `order_status`,
  ADD COLUMN `refunded_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '已退款金额（人民币 CNY，精确到分）' AFTER `refund_status`,
  ADD COLUMN `refunded_at` DATETIME(3) NULL COMMENT '退款完成时间，UTC' AFTER `paid_at`,
  ADD CONSTRAINT `chk_orders_refund_status` CHECK (`refund_status` IN ('NONE', 'REFUNDING', 'REFUNDED', 'FAILED')),
  ADD CONSTRAINT `chk_orders_refund_consistency` CHECK (
    (`refund_status` = 'NONE' AND `refunded_amount` = 0.00 AND `refunded_at` IS NULL)
    OR (`refund_status` = 'REFUNDED' AND `order_status` = 'PAID' AND `refunded_amount` = `total_amount` AND `refunded_at` IS NOT NULL)
    OR (`refund_status` IN ('REFUNDING', 'FAILED') AND `order_status` = 'PAID' AND `refunded_amount` = 0.00 AND `refunded_at` IS NULL)
  );

ALTER TABLE `order_idempotency`
  DROP CHECK `chk_order_idem_scope`,
  MODIFY COLUMN `scope_type` VARCHAR(16) NOT NULL COMMENT '操作作用域：CREATE/PAY/CANCEL/REFUND',
  ADD CONSTRAINT `chk_order_idem_scope` CHECK (`scope_type` IN ('CREATE', 'PAY', 'CANCEL', 'REFUND'));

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
  CONSTRAINT `chk_refund_status_guard` CHECK (
    (`refund_status` = 'SUCCEEDED' AND `successful_order_guard` IS NOT NULL AND `successful_order_guard` = `order_id` AND `completed_at` IS NOT NULL AND `failure_code` IS NULL)
    OR (`refund_status` = 'FAILED' AND `successful_order_guard` IS NULL AND `completed_at` IS NOT NULL AND `failure_code` IS NOT NULL)
  )
) ENGINE=InnoDB COMMENT='支付后取消退款记录；唯一 nullable guard 与订单事务共同保证全额退款不重复';
