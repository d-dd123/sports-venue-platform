-- 增量脚本：补充场馆治理原因字段与统一治理申诉表（请在本地 MySQL 执行一次；若已应用部分变更请按需核对前置状态）

USE `sports_venue_venue_db`;

ALTER TABLE `venue`
  ADD COLUMN `status_reason` VARCHAR(512) NULL COMMENT '最近一次审核驳回或强制下架原因（恢复、审核通过或重提审核时清空）' AFTER `venue_status`;

-- 从历史审计日志回填当前仍处于强下架或审核驳回状态场馆的最新原因
UPDATE `venue` v
SET v.`status_reason` = (
  SELECT l.`reason`
  FROM `venue_audit_log` l
  WHERE l.`target_type` = 'VENUE'
    AND l.`target_id` = CAST(v.`venue_id` AS CHAR)
    AND l.`result` = 'SUCCESS'
    AND l.`action` = 'VENUE_FORCE_OFFLINE'
  ORDER BY l.`occurred_at` DESC, l.`audit_id` DESC
  LIMIT 1
)
WHERE v.`venue_status` = 'FORCED_OFFLINE'
  AND v.`status_reason` IS NULL;

UPDATE `venue` v
SET v.`status_reason` = (
  SELECT l.`reason`
  FROM `venue_audit_log` l
  WHERE l.`target_type` = 'VENUE'
    AND l.`target_id` = CAST(v.`venue_id` AS CHAR)
    AND l.`result` = 'SUCCESS'
    AND l.`action` = 'VENUE_REVIEW_REJECT'
  ORDER BY l.`occurred_at` DESC, l.`audit_id` DESC
  LIMIT 1
)
WHERE v.`review_status` = 'REJECTED'
  AND v.`venue_status` <> 'FORCED_OFFLINE'
  AND v.`status_reason` IS NULL;

CREATE TABLE IF NOT EXISTS `governance_appeal` (
  `appeal_id` BIGINT UNSIGNED NOT NULL COMMENT '应用生成的申诉ID，主键',
  `target_type` VARCHAR(16) NOT NULL COMMENT '申诉目标类型：MERCHANT（商家停用申诉）/VENUE（场馆强下架申诉）',
  `target_id` BIGINT UNSIGNED NOT NULL COMMENT '申诉目标ID（merchant_id 或 venue_id）',
  `merchant_id` BIGINT UNSIGNED NOT NULL COMMENT '所属商家ID',
  `venue_id` BIGINT UNSIGNED NULL COMMENT '关联场馆ID（target_type=VENUE 时有值）',
  `submitted_by_user_id` BIGINT UNSIGNED NOT NULL COMMENT '提交人账号ID（user_account.user_id）',
  `appeal_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '申诉状态：PENDING/APPROVED/REJECTED/CLOSED',
  `pending_target_guard` VARCHAR(48) GENERATED ALWAYS AS (CASE WHEN `appeal_status` = 'PENDING' THEN CONCAT(`target_type`, ':', `target_id`) ELSE NULL END) VIRTUAL COMMENT '待审核唯一防重列（仅PENDING状态非空）',
  `reason_snapshot` VARCHAR(512) NULL COMMENT '提交申诉时的治理原因快照',
  `appeal_content` VARCHAR(512) NOT NULL COMMENT '商家提交的整改说明与申诉正文',
  `contact_name` VARCHAR(64) NULL COMMENT '补充联系人姓名',
  `contact_phone` VARCHAR(32) NULL COMMENT '补充联系电话',
  `reviewed_by_user_id` BIGINT UNSIGNED NULL COMMENT '审核人账号ID',
  `review_reason` VARCHAR(512) NULL COMMENT '平台审核结论或自动关闭原因',
  `reviewed_at` DATETIME(3) NULL COMMENT '审核或关闭时间，按 UTC 写入',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '提交时间，按 UTC 写入',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间，按 UTC 写入',
  `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观并发版本号',
  PRIMARY KEY (`appeal_id`),
  UNIQUE KEY `uk_appeal_pending_guard` (`pending_target_guard`),
  KEY `idx_appeal_merchant_created` (`merchant_id`, `created_at` DESC),
  KEY `idx_appeal_status_created` (`appeal_status`, `created_at` DESC),
  KEY `idx_appeal_target` (`target_type`, `target_id`),
  CONSTRAINT `chk_appeal_target_type` CHECK (`target_type` IN ('MERCHANT', 'VENUE')),
  CONSTRAINT `chk_appeal_target_venue` CHECK ((`target_type` = 'MERCHANT' AND `venue_id` IS NULL) OR (`target_type` = 'VENUE' AND `venue_id` IS NOT NULL)),
  CONSTRAINT `chk_appeal_status` CHECK (`appeal_status` IN ('PENDING', 'APPROVED', 'REJECTED', 'CLOSED'))
) ENGINE=InnoDB COMMENT='平台治理申诉表（统一承载商家停用申诉与场馆强下架申诉）';
