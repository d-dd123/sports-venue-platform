-- 增量脚本：将 booking_compensation_task.task_type 统一调整为四种对账补偿类型并扩宽字段长度
-- 适用场景：sports_venue_booking_db.booking_compensation_task 已存在旧类型（RELEASE_HOLD/CONFIRM_PAID/RELEASE_CLOSED）时迁移。

USE `sports_venue_booking_db`;

ALTER TABLE `booking_compensation_task`
  DROP CHECK `chk_booking_compensation_type`,
  MODIFY COLUMN `task_type` VARCHAR(32) NOT NULL COMMENT '任务类型：RECONCILE_ORDER_PENDING/RECONCILE_PENDING_PAYMENT/RECONCILE_CONFIRMING/RECONCILE_RELEASING';

UPDATE `booking_compensation_task`
SET `task_type` = 'RECONCILE_ORDER_PENDING'
WHERE `task_type` = 'RELEASE_HOLD';

UPDATE `booking_compensation_task`
SET `task_type` = 'RECONCILE_CONFIRMING'
WHERE `task_type` = 'CONFIRM_PAID';

UPDATE `booking_compensation_task` t
LEFT JOIN `booking` b ON b.`booking_id` = t.`booking_id`
SET t.`task_type` = CASE
    WHEN b.`booking_status` = 'RELEASING' THEN 'RECONCILE_RELEASING'
    ELSE 'RECONCILE_PENDING_PAYMENT'
END
WHERE t.`task_type` = 'RELEASE_CLOSED';

ALTER TABLE `booking_compensation_task`
  ADD CONSTRAINT `chk_booking_compensation_type`
    CHECK (`task_type` IN (
      'RECONCILE_ORDER_PENDING',
      'RECONCILE_PENDING_PAYMENT',
      'RECONCILE_CONFIRMING',
      'RECONCILE_RELEASING'
    ));
