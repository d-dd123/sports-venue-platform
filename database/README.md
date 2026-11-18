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

已有数据库的增量结构更新需先核对当前 schema。针对 user-service 的 `nickname`、`token_version` 补列脚本见 `migrations/20261118_user_account_nickname_token_version.sql`；仅在确认两列缺失时执行，不要重复执行。该脚本保留非空昵称，为缺失昵称的旧账号生成基于 user_id 的确定性昵称。

user-service 手机号规则为中国大陆 11 位数字；既有表结构调整脚本见 `migrations/20261118_user_phone_china_mobile.sql`。执行前须确认所有已有手机号符合 11 位数字格式；该脚本只执行一次，不连接数据库自动运行。

首次执行应使用空库。脚本使用 `CREATE DATABASE/TABLE IF NOT EXISTS`，重复执行不会因已存在对象中断，但 `IF NOT EXISTS` 不会更新已有表结构；修改结构后请在本地自行处理旧表，避免误删数据。
