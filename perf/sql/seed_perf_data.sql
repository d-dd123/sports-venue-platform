-- 性能压测专用基础数据初始化脚本（幂等，可重复执行；使用 9000000000000xxxxx 隔离 ID，不影响现有业务数据）
-- 注意：执行前请通过 perf/scripts/prepare-perf-env.ps1 将 __PERF_BCRYPT_HASH__ 替换为有效 BCrypt 摘要

USE `sports_venue_user_db`;

SET @user_role_id = (SELECT `role_id` FROM `role` WHERE `role_code` = 'USER' LIMIT 1);
SET @merchant_role_id = (SELECT `role_id` FROM `role` WHERE `role_code` = 'MERCHANT' LIMIT 1);

-- 1. 批量生成 300 个压测普通用户（user_id: 900000000000001001..900000000000001300, phone: 19900000001..19900000300）
INSERT INTO `user_account` (`user_id`, `phone`, `password_hash`, `nickname`, `account_status`, `token_version`)
WITH RECURSIVE seq(n) AS (
  SELECT 1
  UNION ALL
  SELECT n + 1 FROM seq WHERE n < 300
)
SELECT
  900000000000001000 + n,
  CONCAT('1990000', LPAD(n, 4, '0')),
  '__PERF_BCRYPT_HASH__',
  CONCAT('压测用户', LPAD(n, 3, '0')),
  'ACTIVE',
  0
FROM seq
ON DUPLICATE KEY UPDATE
  `password_hash` = VALUES(`password_hash`),
  `account_status` = 'ACTIVE';

INSERT IGNORE INTO `user_role` (`user_id`, `role_id`, `granted_by_user_id`, `assignment_status`)
WITH RECURSIVE seq(n) AS (
  SELECT 1
  UNION ALL
  SELECT n + 1 FROM seq WHERE n < 300
)
SELECT
  900000000000001000 + n,
  @user_role_id,
  NULL,
  'ACTIVE'
FROM seq;

-- 2. 生成 1 个压测商家主账号（user_id: 900000000000009001, phone: 19900009001）
INSERT INTO `user_account` (`user_id`, `phone`, `password_hash`, `nickname`, `account_status`, `token_version`)
VALUES (
  900000000000009001,
  '19900009001',
  '__PERF_BCRYPT_HASH__',
  '压测商家主账号',
  'ACTIVE',
  0
)
ON DUPLICATE KEY UPDATE
  `password_hash` = VALUES(`password_hash`),
  `account_status` = 'ACTIVE';

INSERT IGNORE INTO `user_role` (`user_id`, `role_id`, `granted_by_user_id`, `assignment_status`)
VALUES
  (900000000000009001, @user_role_id, NULL, 'ACTIVE'),
  (900000000000009001, @merchant_role_id, NULL, 'ACTIVE');

INSERT INTO `merchant_membership` (`membership_id`, `user_id`, `merchant_id`, `status`, `granted_by_user_id`)
VALUES (900000000000019001, 900000000000009001, 900000000000010001, 'ACTIVE', NULL)
ON DUPLICATE KEY UPDATE
  `merchant_id` = 900000000000010001,
  `status` = 'ACTIVE';

-- 3. 创建压测商家主体与标准开放场馆、20 片场地、营业排期与价格规则
USE `sports_venue_venue_db`;

INSERT INTO `merchant` (
  `merchant_id`, `applicant_user_id`, `business_name`, `contact_name`, `contact_phone`,
  `merchant_status`, `reviewed_by_user_id`, `review_reason`
)
VALUES (
  900000000000010001,
  900000000000009001,
  '星动压测体育运营有限公司',
  '压测负责人',
  '19900009001',
  'ACTIVE',
  NULL,
  '性能压测专用已认证商家主体'
)
ON DUPLICATE KEY UPDATE
  `merchant_status` = 'ACTIVE',
  `review_reason` = VALUES(`review_reason`);

INSERT INTO `venue` (
  `venue_id`, `merchant_id`, `venue_name`, `description`, `contact_phone`,
  `province`, `city`, `district`, `address`, `zone_id`,
  `review_status`, `venue_status`, `status_reason`
)
VALUES (
  900000000000020001,
  900000000000010001,
  '星动压测综合羽毛球馆',
  '用于 P0 性能基准测试、高并发余量刷新与防超卖压测的标准场馆（20 片场地）',
  '19900009001',
  '上海市',
  '上海市',
  '浦东新区',
  '世纪大道压测路100号',
  'Asia/Shanghai',
  'APPROVED',
  'OPEN',
  NULL
)
ON DUPLICATE KEY UPDATE
  `review_status` = 'APPROVED',
  `venue_status` = 'OPEN',
  `status_reason` = NULL;

INSERT IGNORE INTO `venue_sport_type` (`venue_id`, `sport_type`)
VALUES
  (900000000000020001, 'BADMINTON'),
  (900000000000020001, 'BASKETBALL');

-- 16 片羽毛球场（01..16）+ 4 片篮球场（01..04）
INSERT INTO `court` (`court_id`, `venue_id`, `court_code`, `sport_type`, `court_status`)
WITH RECURSIVE bad_seq(n) AS (
  SELECT 1
  UNION ALL
  SELECT n + 1 FROM bad_seq WHERE n < 16
)
SELECT
  900000000000030000 + n,
  900000000000020001,
  LPAD(n, 2, '0'),
  'BADMINTON',
  'ACTIVE'
FROM bad_seq
ON DUPLICATE KEY UPDATE
  `court_status` = 'ACTIVE';

INSERT INTO `court` (`court_id`, `venue_id`, `court_code`, `sport_type`, `court_status`)
WITH RECURSIVE bsk_seq(n) AS (
  SELECT 1
  UNION ALL
  SELECT n + 1 FROM bsk_seq WHERE n < 4
)
SELECT
  900000000000030016 + n,
  900000000000020001,
  LPAD(n, 2, '0'),
  'BASKETBALL',
  'ACTIVE'
FROM bsk_seq
ON DUPLICATE KEY UPDATE
  `court_status` = 'ACTIVE';

-- 周一至周日营业排期：08:00 - 22:00
INSERT INTO `business_schedule_rule` (`schedule_id`, `venue_id`, `weekday`, `is_open`, `open_time`, `close_time`)
WITH RECURSIVE wk(d) AS (
  SELECT 1
  UNION ALL
  SELECT d + 1 FROM wk WHERE d < 7
)
SELECT
  900000000000040000 + d,
  900000000000020001,
  d,
  1,
  '08:00:00',
  '22:00:00'
FROM wk
ON DUPLICATE KEY UPDATE
  `is_open` = 1,
  `open_time` = '08:00:00',
  `close_time` = '22:00:00';

-- 分时价格规则：
-- 羽毛球 08:00-18:00 = 60.00 元/小时，18:00-22:00 = 80.00 元/小时
-- 篮球   08:00-22:00 = 120.00 元/小时
INSERT INTO `price_rule` (
  `price_rule_id`, `venue_id`, `price_scope`, `sport_type`, `court_id`,
  `calendar_scope`, `weekday`, `business_date`, `start_time`, `end_time`, `amount`
)
WITH RECURSIVE wk(d) AS (
  SELECT 1
  UNION ALL
  SELECT d + 1 FROM wk WHERE d < 7
)
SELECT 900000000000050100 + d, 900000000000020001, 'SPORT_TYPE', 'BADMINTON', NULL, 'WEEKLY', d, NULL, '08:00:00', '18:00:00', 60.00 FROM wk
UNION ALL
SELECT 900000000000050200 + d, 900000000000020001, 'SPORT_TYPE', 'BADMINTON', NULL, 'WEEKLY', d, NULL, '18:00:00', '22:00:00', 80.00 FROM wk
UNION ALL
SELECT 900000000000050300 + d, 900000000000020001, 'SPORT_TYPE', 'BASKETBALL', NULL, 'WEEKLY', d, NULL, '08:00:00', '22:00:00', 120.00 FROM wk
ON DUPLICATE KEY UPDATE
  `start_time` = VALUES(`start_time`),
  `end_time` = VALUES(`end_time`),
  `amount` = VALUES(`amount`);
