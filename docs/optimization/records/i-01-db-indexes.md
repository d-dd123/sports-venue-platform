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
