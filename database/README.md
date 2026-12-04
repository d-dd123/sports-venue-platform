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

## 2. 历史增量迁移脚本（仅旧库按需执行）

若你的本地数据库来自早期版本且尚未包含新字段/新表，可核对库内现状后按时间顺序按需执行 [migrations/](migrations/) 目录下的增量脚本（**全新环境按第 1 节执行完 4 个基线 SQL 即可，无需再跑增量脚本**）：

| 脚本 | 所属库 | 变更内容摘要 |
| --- | --- | --- |
| [20261118_user_account_nickname_token_version.sql](migrations/20261118_user_account_nickname_token_version.sql) | `sports_venue_user_db` | 补充 `nickname`、`token_version` 列并回填历史账号昵称 |
| [20261118_user_phone_china_mobile.sql](migrations/20261118_user_phone_china_mobile.sql) | `sports_venue_user_db` | 收紧手机号为 11 位中国大陆手机号正则约束 |
| [20261126_add_merchant_role.sql](migrations/20261126_add_merchant_role.sql) | `sports_venue_user_db` | 增量写入 `MERCHANT` 角色 |
| [20261201_booking_compensation_task_types.sql](migrations/20261201_booking_compensation_task_types.sql) | `sports_venue_booking_db` | 扩宽 `booking_compensation_task.task_type` 长度 |
| [20261204_post_payment_cancel_refund.sql](migrations/20261204_post_payment_cancel_refund.sql) | `sports_venue_booking_db` / `sports_venue_order_db` | 支付后取消退款字段、`CANCEL_PENDING` 与 `refund_record` 表 |
| [20261204_governance_appeal_and_venue_reason.sql](migrations/20261204_governance_appeal_and_venue_reason.sql) | `sports_venue_venue_db` | 补充 `venue.status_reason` 与统一 `governance_appeal` 表 |
| [20261204_booking_active_unpaid_user_guard.sql](migrations/20261204_booking_active_unpaid_user_guard.sql) | `sports_venue_booking_db` | 新增 `active_unpaid_user_guard` 虚拟列与唯一索引防止并发绕过限单 |
