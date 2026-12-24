# 数据库初始化与迁移说明

要求 **MySQL 8.0.16+**（确保 `CHECK` 约束与虚拟生成列唯一索引生效）。

## 1. 全新空库初始化

首次请在空库环境按以下顺序执行 4 个服务建表脚本（每个服务独享独立 Schema，禁止跨库外键或直连对方数据表）：

1. [user-service.sql](user-service.sql)：`sports_venue_user_db`
2. [venue-service.sql](venue-service.sql)：`sports_venue_venue_db`
3. [booking-service.sql](booking-service.sql)：`sports_venue_booking_db`
4. [order-service.sql](order-service.sql)：`sports_venue_order_db`

Windows 命令提示符中，在项目根目录逐个运行：

```bat
mysql --default-character-set=utf8mb4 -u root -p < database\user-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\venue-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\booking-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\order-service.sql
```

也可以在 MySQL Workbench 中连接本机 MySQL 后，依上述顺序逐个打开并执行脚本。

- [user-service.sql](user-service.sql) 仅初始化 `USER`、`PLATFORM_ADMIN`、`MERCHANT` 三个基础角色；**不会写入示例用户、明文密码或测试商家**（首个 `PLATFORM_ADMIN` 可通过 `user-service` 的受控初始化配置创建）。
- 各基准 SQL 使用 `CREATE DATABASE/TABLE IF NOT EXISTS`，仅面向空库首次建表，不会自动变更既有表结构。

## 2. 增量迁移脚本（仅已有库按需执行）

当前 4 个基线 SQL 已与本机库表结构完全对齐，历史早期增量脚本已归档清理。后续若对表结构或索引进行增量优化，迁移脚本将存放在 `migrations/` 目录，并在下表记录每个脚本**针对的问题**与**做的改动**（**全新空库按第 1 节执行完 4 个基线 SQL 即可，无需再跑增量脚本**）：

| 脚本 | 所属库 | 针对的问题 | 做的改动 |
| --- | --- | --- | --- |
| [20261223_i01_write_lock_indexes.sql](migrations/20261223_i01_write_lock_indexes.sql) | `sports_venue_booking_db` / `sports_venue_order_db` | `occupancy_slot`、`booking_idempotency` 按 `booking_id` 更新/删除及 `message_outbox` 每 2s `recoverStuckSending` 无索引，在 `REPEATABLE READ` 下触发 InnoDB 全表 Next-Key 排他锁（阻塞并发下单/支付并易发死锁），且 `findDueEventIds` 全表扫 | 为 `occupancy_slot` 新增 `idx_occupancy_booking_status (booking_id, occupancy_status)`；为 `booking_idempotency` 新增 `idx_booking_idem_booking_status (booking_id, operation_status)`；为 `message_outbox` 新增 `idx_outbox_status_next (publish_status, next_attempt_at, deliver_after, created_at)` |
| [20261224_i01_query_and_schedule_indexes.sql](migrations/20261224_i01_query_and_schedule_indexes.sql) | 全部 4 个业务库 | 定时超时关单、僵尸预约/补偿任务扫描与用户/商家/平台高频分页列表均缺少二级索引，导致持续全表扫描与 `filesort` | 为 `booking`、`booking_compensation_task`、`orders`、`venue`、`price_rule`、`merchant`、`user_account`、`user_role` 共补齐/扩展 14 条二级索引（其中 `idx_venue_merchant`、`idx_price_venue` 扩展为复合索引） |
