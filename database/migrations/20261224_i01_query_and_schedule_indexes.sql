-- 增量脚本（I-01）：为四库定时扫表任务与三端高频分页查询补齐二级索引，消除全表扫描与 filesort
-- 针对的问题：
--   1) sports_venue_booking_db.booking 与 booking_compensation_task 缺少用户分页与定时僵尸/补偿扫描索引；
--   2) sports_venue_order_db.orders 缺少定时超时关单扫描及用户/商家/平台三端订单分页索引；
--   3) sports_venue_venue_db.venue、price_rule、merchant 缺少公开状态筛选、创建时间排序及按营业日查价索引；
--   4) sports_venue_user_db.user_account 与 user_role 缺少按状态分页及按角色反查计数覆盖索引。
-- 说明：仅用于已有旧库一次性增量迁移；全新空库直接执行 database/*.sql 即可，无需重复执行本脚本。

-- ============================================================
-- 1. sports_venue_booking_db
-- ============================================================
USE `sports_venue_booking_db`;

ALTER TABLE `booking`
  ADD KEY `idx_booking_user_created` (`user_id`, `created_at` DESC, `booking_id` DESC),
  ADD KEY `idx_booking_status_expires` (`booking_status`, `hold_expires_at`),
  ADD KEY `idx_booking_status_updated` (`booking_status`, `updated_at`);

ALTER TABLE `booking_compensation_task`
  ADD KEY `idx_comp_task_status_next` (`task_status`, `next_attempt_at`, `task_id`);

-- ============================================================
-- 2. sports_venue_order_db
-- ============================================================
USE `sports_venue_order_db`;

ALTER TABLE `orders`
  ADD KEY `idx_orders_status_deadline` (`order_status`, `payment_deadline`, `order_id`),
  ADD KEY `idx_orders_user_created` (`user_id`, `created_at` DESC, `order_id` DESC),
  ADD KEY `idx_orders_merchant_created` (`merchant_id_snapshot`, `created_at` DESC, `order_id` DESC),
  ADD KEY `idx_orders_created` (`created_at` DESC, `order_id` DESC);

-- ============================================================
-- 3. sports_venue_venue_db
-- ============================================================
USE `sports_venue_venue_db`;

ALTER TABLE `venue`
  DROP INDEX `idx_venue_merchant`,
  ADD KEY `idx_venue_merchant_created` (`merchant_id`, `created_at` DESC),
  ADD KEY `idx_venue_public_filter` (`review_status`, `venue_status`, `city`, `district`);

ALTER TABLE `price_rule`
  DROP INDEX `idx_price_venue`,
  ADD KEY `idx_price_venue_calendar` (`venue_id`, `calendar_scope`, `weekday`, `business_date`);

ALTER TABLE `merchant`
  ADD KEY `idx_merchant_status_created` (`merchant_status`, `created_at` DESC);

-- ============================================================
-- 4. sports_venue_user_db
-- ============================================================
USE `sports_venue_user_db`;

ALTER TABLE `user_account`
  ADD KEY `idx_user_status_created` (`account_status`, `created_at` DESC, `user_id` DESC);

ALTER TABLE `user_role`
  ADD KEY `idx_user_role_role_status` (`role_id`, `assignment_status`, `user_id`);
