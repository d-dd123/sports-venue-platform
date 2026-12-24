# I-01：数据库二级索引与低效查询优化

## 1. 核心写表补齐二级索引，消除 InnoDB 全表 Next-Key 锁

### 解决的问题
- `sports_venue_booking_db.occupancy_slot`、`booking_idempotency` 按 `booking_id` 更新/删除无索引，在 `REPEATABLE READ` 下触发 InnoDB 全表 Next-Key 锁。
- `sports_venue_order_db.message_outbox` 无状态索引，每 2 秒的 `recoverStuckSending` 锁住全表阻塞支付/取消/退款写事件，`findDueEventIds` 全表扫。
- 迁移脚本：[20261223_i01_write_lock_indexes.sql](../../../database/migrations/20261223_i01_write_lock_indexes.sql)

### 前后效果变化（MySQL 8.0.46 `EXPLAIN` 实测）

| 语句 | 改造前 (`type` / `key` / `Extra`) | 改造后 (`type` / `key` / `Extra`) | 变化 |
| :--- | :--- | :--- | :--- |
| `occupancy_slot` `DELETE`（释放占片） | `ALL` / `NULL` / `Using where` | `range` / `idx_occupancy_booking_status` / `Using where` | 全表扫加锁 → 仅锁目标 `booking_id` 占片行 |
| `occupancy_slot` `UPDATE`（确认/续期） | `index` / `PRIMARY` / `Using where` | `range` / `idx_occupancy_booking_status` / `Using where; Using temporary` | 聚簇全表扫加锁 → 仅锁目标 `booking_id` 占片行 |
| `booking_idempotency` `UPDATE`（补偿回调） | `index` / `PRIMARY` / `Using where` | `range` / `idx_booking_idem_booking_status` / `Using where; Using temporary` | 聚簇全表扫加锁 → 仅锁目标 `booking_id` 幂等行 |
| `message_outbox` `UPDATE`（`recoverStuckSending`） | `index` / `PRIMARY` / `Using where` | `range` / `idx_outbox_status_next` / `Using where; Using temporary` | 聚簇全表扫加锁 → 仅锁 `SENDING` 区间，与 `PENDING` 写入隔离 |
| `message_outbox` `SELECT`（`findDueEventIds`） | `ALL` / `NULL` / `Using where; Using filesort` | `range` / `idx_outbox_status_next` / `Using where; Using index; Using filesort` | 全表扫 + 回表 → 覆盖索引免回表（`Using index`） |

## 2. 改写绕过唯一守卫索引的 3 处查询 SQL

### 解决的问题
- `BookingMapper.countActiveUnpaidByUserId` 查询 `user_id + booking_status` 绕过 `uk_booking_active_unpaid_user`，每次下单全表扫描 `booking`。
- `PaymentRecordMapper.findSucceededByOrderId`、`RefundRecordMapper.findSucceededByOrderId` 按 `order_id + status` 查询，绕过 `uk_payment_success_guard` / `uk_refund_success_guard`，需扫描该单全部历史尝试并回表过滤。
- 修改文件：[BookingMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L16-L21)、[PaymentRecordMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/payment/mapper/PaymentRecordMapper.java#L36-L43)、[RefundRecordMapper.java](../../../order-service/src/main/java/com/sportsvenue/order/refund/mapper/RefundRecordMapper.java#L40-L49)

### 前后效果变化（MySQL 8.0.46 `EXPLAIN` 实测）

| 语句 | 改造前 (`type` / `key` / `Extra`) | 改造后 (`type` / `key` / `Extra`) | 变化 |
| :--- | :--- | :--- | :--- |
| `booking` `countActiveUnpaidByUserId` | `ALL` / `NULL` / `Using where` | `const`（`uk_booking_active_unpaid_user`；无匹配时 `no matching row in const table`） | 每次下单全表扫 → 唯一索引直接点查 |
| `payment_record` `findSucceededByOrderId` | `ref` / `uk_payment_order_request` / `Using where`（`filtered=25%`） | `const` / `uk_payment_success_guard` / `NULL`（`filtered=100%`） | 扫多条尝试并回表过滤 → 唯一索引单行点查 |
| `refund_record` `findSucceededByOrderId` | `ref` / `uk_refund_order_request` / `Using where`（`filtered=50%`） | `const` / `uk_refund_success_guard` / `NULL`（`filtered=100%`） | 扫多条尝试并回表过滤 → 唯一索引单行点查 |

## 3. 定时扫表与三端高频分页补齐二级索引

### 解决的问题
- `booking`、`booking_compensation_task`、`orders` 的定时超时关单/僵尸/补偿扫描与用户/商家/平台分页均无二级索引，持续触发全表扫描与 `filesort`。
- `venue`、`price_rule`、`merchant`、`user_account`、`user_role` 缺少状态筛选、创建时间倒序或按角色反查计数索引。
- 迁移脚本与同步改动：[20261224_i01_query_and_schedule_indexes.sql](../../../database/migrations/20261224_i01_query_and_schedule_indexes.sql)、[BookingMapper.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/mapper/BookingMapper.java#L224-L238)

### 前后效果变化（MySQL 8.0.46 `EXPLAIN` 实测）

| 语句                                    | 改造前 (`type` / `key` / `Extra`)                           | 改造后 (`type` / `key` / `Extra`)                                                           | 变化                       |
| :------------------------------------ | :------------------------------------------------------- | :--------------------------------------------------------------------------------------- | :----------------------- |
| `booking` 用户分页（`/api/bookings/me`）    | `ALL` / `NULL` / `Using where; Using filesort`           | `ref` / `idx_booking_user_created` / `NULL`                                              | 消除全表扫与 `filesort`        |
| `booking` 僵尸扫描（`PENDING_PAYMENT`）     | `ALL` / `NULL` / `Using where; Using filesort`           | `range` / `idx_booking_status_expires` / `Using where; Using index`                      | 索引范围扫描，消除 `filesort`     |
| `booking` 僵尸扫描（其余 4 类状态）              | `ALL` / `NULL` / `Using where; Using filesort`           | `range` / `idx_booking_status_updated` / `Using where; Using index`                      | 索引范围扫描，消除 `filesort`     |
| `booking_compensation_task` 到期任务扫描    | `ALL` / `NULL` / `Using where; Using filesort`           | `range` / `idx_comp_task_status_next` / `Using where; Using index; Using filesort`       | 走二级索引免回表定位到期任务           |
| `orders` 每 5s 超时关单扫描                  | `ALL` / `NULL` / `Using where; Using filesort`           | `range` / `idx_orders_status_deadline` / `Using where; Using index`                      | 覆盖索引免回表，消除 `filesort`    |
| `orders` 用户分页（`/api/orders/me`）       | `ALL` / `NULL` / `Using where; Using filesort`           | `ref` / `idx_orders_user_created` / `NULL`                                               | 消除全表扫与 `filesort`        |
| `orders` 商家分页（`/api/merchant/orders`） | `ALL` / `NULL` / `Using where; Using filesort`           | `ref` / `idx_orders_merchant_created` / `NULL`                                           | 消除全表扫与 `filesort`        |
| `orders` 平台默认分页（`/api/admin/orders`）  | `ALL` / `NULL` / `Using filesort`                        | `index` / `idx_orders_created` / `NULL`（本机仅 10 行时优化器按代价选扫表，`FORCE INDEX` 实测零 `filesort`） | 大表分页按索引顺序读，消除 `filesort` |
| `venue` 商家场馆分页（`/api/venues/mine`）    | `ref` / `idx_venue_merchant` / `Using filesort`          | `ref` / `idx_venue_merchant_created` / `NULL`                                            | 消除 `filesort`            |
| `venue` 公开场馆状态+地区筛选                   | `ALL` / `NULL` / `Using where`                           | `range` / `idx_venue_public_filter` / `Using index condition`                            | 配合前缀地区条件走复合索引与 ICP       |
| `price_rule` 按营业日查询规则                 | `ref` / `idx_price_venue` / `Using where`（`filtered=5%`） | `range` / `idx_price_venue_calendar` / `Using index condition`（`filtered=100%`）          | 精准命中目标星期/日期区间            |
| `merchant` 平台入驻列表                     | `ALL` / `NULL` / `Using where; Using filesort`           | `ref` / `idx_merchant_status_created` / `NULL`                                           | 消除全表扫与 `filesort`        |
| `user_account` 平台用户按状态分页              | `ALL` / `NULL` / `Using where; Using filesort`           | `ref`/`range` / `idx_user_status_created` / `NULL` 或 `Using index condition`             | 消除全表扫与 `filesort`        |
| `user_role` 管理员人数统计                   | `ALL` / `NULL` / `Using where`（`rows=323`）               | `ref` / `idx_user_role_role_status` / `Using index`（`rows=1`）                            | 覆盖索引免回表，扫描行显著下降          |

## 4. 右前缀匹配改写、价格规则 SQL 下推与分页最大页码限制

### 解决的问题
- 订单号 `orderNo`、场馆地区 `city`/`district`、用户手机号 `phone` 使用前导 `%` 模糊查导致已有索引失效（且 `orderNo` 未转义通配符）。
- `PriceRuleService` 仅按 `venue_id` 全量捞出所有星期与过期历史特殊日期规则到内存过滤。
- 4 个服务分页列表均未限制最大 `page` 页码，大偏移深分页存在拖垮 DB 风险。
- 修改文件：[OrderService.java](../../../order-service/src/main/java/com/sportsvenue/order/order/service/OrderService.java#L478-L488)、[BookingService.java](../../../booking-service/src/main/java/com/sportsvenue/booking/booking/service/BookingService.java#L223-L228)、[PublicVenueService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/discovery/service/PublicVenueService.java#L87-L92)、[PriceRuleService.java](../../../venue-service/src/main/java/com/sportsvenue/venue/pricing/service/PriceRuleService.java#L123-L170)、[AdminUserService.java](../../../user-service/src/main/java/com/sportsvenue/user/admin/service/AdminUserService.java#L81-L84) 及 7 个分页 Controller。

### 前后效果变化（MySQL 8.0.46 `EXPLAIN` 实测）

| 场景 / 语句                      | 改造前 (`type` / `key` / `rows` / `Extra`)                | 改造后 (`type` / `key` / `rows` / `Extra`)                                           | 变化                           |
| :--------------------------- | :----------------------------------------------------- | :-------------------------------------------------------------------------------- | :--------------------------- |
| `orders` `orderNo` 筛选        | `ALL` / `NULL` / `10` / `Using where; Using filesort`  | `range` / `uk_orders_order_no` / `1` / `Using index condition; Using filesort`    | 全表扫 → 命中唯一索引范围扫描             |
| `venue` `city`/`district` 筛选 | `ALL` / `NULL` / `16` / `Using where`                  | `range` / `idx_venue_public_filter` / `2` / `Using index condition`               | 全表扫 → 命中复合索引与 ICP            |
| `user_account` `phone` 筛选    | `ALL` / `NULL` / `313` / `Using where; Using filesort` | `range` / `uk_user_account_phone` / `2` / `Using index condition; Using filesort` | 全表扫 → 命中唯一索引范围扫描             |
| `price_rule` 按营业日查询规则        | `ref` / `idx_price_venue_calendar` / `39` / `NULL`     | `range` / `idx_price_venue_calendar` / `8` / `Using index condition`              | 扫描行数 39 → 8（-79%），不再捞出过期历史规则 |
| 全部 11 个分页入口                  | 无 `page` 上限                                            | 统一限制 `1 <= page <= 1000`（超限返回 400）                                                | 阻断恶意大偏移深分页                   |
