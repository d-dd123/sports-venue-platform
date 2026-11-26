-- 增量脚本：为 sports_venue_user_db.role 补充 MERCHANT（商家）全局角色
-- 适用场景：role 表已存在历史数据时，幂等新增商家角色而不重建表。

USE `sports_venue_user_db`;

INSERT INTO `role` (`role_id`, `role_code`, `role_name`)
SELECT 3, 'MERCHANT', '商家'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `role` WHERE `role_code` = 'MERCHANT');
