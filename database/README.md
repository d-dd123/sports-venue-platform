# 本地建表

要求 MySQL 8.0.16+（CHECK 约束需实际生效）。首次请在空库环境按顺序执行：

1. `user-service.sql`：`sports_venue_user_db`
2. `venue-service.sql`：`sports_venue_venue_db`
3. `booking-service.sql`：`sports_venue_booking_db`
4. `order-service.sql`：`sports_venue_order_db`

Windows 命令提示符中，在项目根目录逐个运行：

```bat
mysql --default-character-set=utf8mb4 -u root -p < database\user-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\venue-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\booking-service.sql
mysql --default-character-set=utf8mb4 -u root -p < database\order-service.sql
```

MySQL Workbench：连接本机 MySQL，依上述顺序分别打开 SQL 文件并执行脚本。

user-service 脚本只初始化 `USER`、`PLATFORM_ADMIN` 角色；不会创建示例用户、密码或商家。商家 OWNER 由 `merchant_membership` 表达。

首次执行应使用空库。脚本使用 `CREATE DATABASE/TABLE IF NOT EXISTS`，重复执行不会因已存在对象中断，但 `IF NOT EXISTS` 不会更新已有表结构；修改结构后请在本地自行处理旧表，避免误删数据。
