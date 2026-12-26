package com.sportsvenue.user.audit.service;

import com.sportsvenue.common.web.RequestIdContext;
import com.sportsvenue.user.audit.constant.AuditResult;
import com.sportsvenue.user.audit.entity.AdminAuditLogEntity;
import com.sportsvenue.user.audit.mapper.AdminAuditLogMapper;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 用户域追加式审计日志服务：记录平台管理员对账号状态、昵称及管理员角色的管理操作。
 */
@Service
public class AdminAuditService {

    private final AdminAuditLogMapper auditLogMapper;
    private final Clock clock;

    public AdminAuditService(AdminAuditLogMapper auditLogMapper, Clock applicationClock) {
        this.auditLogMapper = auditLogMapper;
        this.clock = applicationClock;
    }

    public void recordSuccess(
            Long operatorUserId,
            String action,
            String targetType,
            String targetId,
            String reason
    ) {
        AdminAuditLogEntity logEntity = new AdminAuditLogEntity();
        logEntity.setOperatorUserId(operatorUserId);
        logEntity.setAction(action);
        logEntity.setTargetType(targetType);
        logEntity.setTargetId(targetId);
        logEntity.setResult(AuditResult.SUCCESS);
        logEntity.setReason(reason);
        logEntity.setOccurredAt(LocalDateTime.now(clock));
        logEntity.setTraceId(RequestIdContext.currentRequestId());

        if (auditLogMapper.insert(logEntity) != 1) {
            throw new IllegalStateException("写入平台用户管理审计记录失败");
        }
    }
}
