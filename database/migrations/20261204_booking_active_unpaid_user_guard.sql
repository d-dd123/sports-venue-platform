-- 增量脚本：为 booking 表增加单用户活跃未支付预约虚拟守卫列与唯一索引，防止并发绕过“每人最多 1 笔待支付预约”上限

USE `sports_venue_booking_db`;

ALTER TABLE `booking`
  ADD COLUMN `active_unpaid_user_guard` BIGINT UNSIGNED GENERATED ALWAYS AS (
    CASE WHEN `booking_status` IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT') THEN `user_id` ELSE NULL END
  ) VIRTUAL COMMENT '单用户活跃未支付预约并发唯一守卫（仅CREATING/ORDER_PENDING/PENDING_PAYMENT非空）' AFTER `booking_status`,
  ADD UNIQUE KEY `uk_booking_active_unpaid_user` (`active_unpaid_user_guard`);
