-- 增量脚本（I-01）：为核心写表补齐二级索引，消除无索引 UPDATE/DELETE 触发的 InnoDB 全表 Next-Key 锁
-- 针对的问题：
--   1) sports_venue_booking_db.occupancy_slot 仅含 PK(court_id, slot_start_at_utc)，按 booking_id 回写截止时间/确认/释放/退款占片会全表加 Next-Key X 锁，阻塞其他场地新下单并引发死锁；
--   2) sports_venue_booking_db.booking_idempotency 仅含 PK(user_id, idempotency_key)，按 booking_id 回调更新 COMPENSATING 记录会锁全表，阻塞新下单写入幂等键；
--   3) sports_venue_order_db.message_outbox 仅含 PK(event_id)，每 2s 的 recoverStuckSending 会锁住整张发件箱表并阻塞并发支付/取消/退款写事件，findDueEventIds 亦持续全表扫。
-- 说明：仅用于已有旧库一次性增量迁移；全新空库直接执行 database/*.sql 即可，无需重复执行本脚本。

USE `sports_venue_booking_db`;

ALTER TABLE `occupancy_slot`
  ADD KEY `idx_occupancy_booking_status` (`booking_id`, `occupancy_status`);

ALTER TABLE `booking_idempotency`
  ADD KEY `idx_booking_idem_booking_status` (`booking_id`, `operation_status`);

USE `sports_venue_order_db`;

ALTER TABLE `message_outbox`
  ADD KEY `idx_outbox_status_next` (`publish_status`, `next_attempt_at`, `deliver_after`, `created_at`);
