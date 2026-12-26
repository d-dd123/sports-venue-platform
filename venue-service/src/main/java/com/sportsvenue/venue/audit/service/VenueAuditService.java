package com.sportsvenue.venue.audit.service;

import com.sportsvenue.common.web.RequestIdContext;
import com.sportsvenue.venue.audit.constant.AuditResult;
import com.sportsvenue.venue.audit.entity.VenueAuditLogEntity;
import com.sportsvenue.venue.audit.mapper.VenueAuditLogMapper;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 场馆域追加式审计记录服务：用于平台审核、状态变更等关键管理操作留痕。
 */
@Service
public class VenueAuditService {

    private final VenueAuditLogMapper auditLogMapper;
    private final Clock clock;

    public VenueAuditService(VenueAuditLogMapper auditLogMapper, Clock applicationClock) {
        this.auditLogMapper = auditLogMapper;
        this.clock = applicationClock;
    }

    public void recordSuccess(
            Long operatorUserId,
            String action,
            String targetType,
            String targetId,
            Long beforeVersion,
            Long afterVersion,
            String reason
    ) {
        VenueAuditLogEntity logEntity = new VenueAuditLogEntity();
        logEntity.setOperatorUserId(operatorUserId);
        logEntity.setAction(action);
        logEntity.setTargetType(targetType);
        logEntity.setTargetId(targetId);
        logEntity.setBeforeVersion(beforeVersion);
        logEntity.setAfterVersion(afterVersion);
        logEntity.setResult(AuditResult.SUCCESS);
        logEntity.setReason(reason);
        logEntity.setOccurredAt(LocalDateTime.now(clock));
        logEntity.setTraceId(RequestIdContext.currentRequestId());

        if (auditLogMapper.insert(logEntity) != 1) {
            throw new IllegalStateException("写入场馆审计记录失败");
        }
    }
}
