-- 仅清理压测产生的预约与订单记录，绝不触碰非压测数据（900000000000020001 场馆及 900000000000001001..1300 账号）

USE `sports_venue_booking_db`;

CREATE TEMPORARY TABLE IF NOT EXISTS `tmp_perf_booking_ids` AS
SELECT `booking_id`
FROM `booking`
WHERE `venue_id` = 900000000000020001
   OR `user_id` BETWEEN 900000000000001001 AND 900000000000001300;

DELETE FROM `occupancy_slot`
WHERE `court_id` BETWEEN 900000000000030001 AND 900000000000030020
   OR `booking_id` IN (SELECT `booking_id` FROM `tmp_perf_booking_ids`);

DELETE FROM `booking_slot`
WHERE `booking_id` IN (SELECT `booking_id` FROM `tmp_perf_booking_ids`);

DELETE FROM `booking_compensation_task`
WHERE `booking_id` IN (SELECT `booking_id` FROM `tmp_perf_booking_ids`);

DELETE FROM `booking_idempotency`
WHERE `user_id` BETWEEN 900000000000001001 AND 900000000000001300
   OR `booking_id` IN (SELECT `booking_id` FROM `tmp_perf_booking_ids`);

DELETE FROM `booking`
WHERE `booking_id` IN (SELECT `booking_id` FROM `tmp_perf_booking_ids`);

DROP TEMPORARY TABLE IF EXISTS `tmp_perf_booking_ids`;

USE `sports_venue_order_db`;

CREATE TEMPORARY TABLE IF NOT EXISTS `tmp_perf_orders` AS
SELECT `order_id`, `booking_id`
FROM `orders`
WHERE `venue_id` = 900000000000020001
   OR `user_id` BETWEEN 900000000000001001 AND 900000000000001300;

DELETE FROM `order_price_snapshot`
WHERE `order_id` IN (SELECT `order_id` FROM `tmp_perf_orders`);

DELETE FROM `payment_record`
WHERE `order_id` IN (SELECT `order_id` FROM `tmp_perf_orders`);

DELETE FROM `refund_record`
WHERE `order_id` IN (SELECT `order_id` FROM `tmp_perf_orders`);

DELETE FROM `order_idempotency`
WHERE `scope_type` = 'CREATE'
  AND `scope_id` IN (SELECT `booking_id` FROM `tmp_perf_orders`);

DELETE FROM `order_idempotency`
WHERE `scope_type` IN ('PAY', 'CANCEL', 'REFUND')
  AND `scope_id` IN (SELECT `order_id` FROM `tmp_perf_orders`);

DELETE FROM `message_outbox`
WHERE `aggregate_type` = 'ORDER'
  AND `aggregate_id` IN (SELECT CAST(`order_id` AS CHAR) FROM `tmp_perf_orders`);

DELETE FROM `orders`
WHERE `order_id` IN (SELECT `order_id` FROM `tmp_perf_orders`);

DROP TEMPORARY TABLE IF EXISTS `tmp_perf_orders`;
