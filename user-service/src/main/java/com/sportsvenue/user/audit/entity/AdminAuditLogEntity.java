package com.sportsvenue.user.audit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("admin_audit_log")
public class AdminAuditLogEntity {

    @TableId(value = "audit_id", type = IdType.ASSIGN_ID)
    private Long auditId;

    private Long operatorUserId;
    private String action;
    private String targetType;
    private String targetId;
    private String result;
    private String reason;
    private LocalDateTime occurredAt;
    private String traceId;
}
