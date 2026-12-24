package com.sportsvenue.booking.inbox.service;

import com.sportsvenue.booking.inbox.constant.InboxProcessStatus;
import com.sportsvenue.booking.inbox.entity.MessageInboxEntity;
import com.sportsvenue.booking.inbox.mapper.MessageInboxMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 预约消费幂等收件箱服务：拥有 message_inbox 表写权限。
 */
@Service
public class MessageInboxService {

    private static final int MAX_ERROR_LENGTH = 500;

    private final MessageInboxMapper messageInboxMapper;

    public MessageInboxService(MessageInboxMapper messageInboxMapper) {
        this.messageInboxMapper = messageInboxMapper;
    }

    /**
     * 在当前事务内占领事件处理权（采用 Insert-First 避免 InnoDB RR 下先查空隙加 Gap Lock 导致并发死锁）。
     *
     * @return true 表示本事件已处于 DONE 终态（可直接幂等跳过）；false 表示已占领为 PROCESSING 需继续处理
     */
    public boolean claimInCurrentTransaction(
            String consumerName,
            String eventId,
            String eventType,
            LocalDateTime nowUtc
    ) {
        MessageInboxEntity entity = new MessageInboxEntity();
        entity.setConsumerName(consumerName);
        entity.setEventId(eventId);
        entity.setEventType(eventType);
        entity.setProcessStatus(InboxProcessStatus.PROCESSING);
        entity.setReceivedAt(nowUtc);
        entity.setProcessedAt(null);
        entity.setLastError(null);

        if (messageInboxMapper.insertIgnoreProcessing(entity) == 1) {
            return false;
        }

        MessageInboxEntity existing = messageInboxMapper.findByKeyForUpdate(consumerName, eventId);
        if (existing == null) {
            messageInboxMapper.insertProcessing(entity);
            return false;
        }
        if (InboxProcessStatus.DONE.equals(existing.getProcessStatus())) {
            return true;
        }
        messageInboxMapper.markProcessing(consumerName, eventId);
        return false;
    }

    /**
     * 检查指定事件是否已消费完成（只读主键查询，不加行锁）。
     */
    public boolean isDone(String consumerName, String eventId) {
        String status = messageInboxMapper.findProcessStatus(consumerName, eventId);
        return InboxProcessStatus.DONE.equals(status);
    }

    /**
     * 在当前事务内标记事件消费完成。
     */
    public void markDone(String consumerName, String eventId, LocalDateTime processedAtUtc) {
        messageInboxMapper.markDone(consumerName, eventId, processedAtUtc);
    }

    /**
     * 业务事务回滚后，单独记录可重试状态与最近错误摘要（不覆盖已 DONE 状态）。
     */
    public void recordRetry(
            String consumerName,
            String eventId,
            String eventType,
            LocalDateTime nowUtc,
            String errorSummary
    ) {
        messageInboxMapper.upsertRetry(
                consumerName,
                eventId,
                eventType,
                nowUtc,
                truncateError(errorSummary)
        );
    }

    private String truncateError(String errorSummary) {
        if (errorSummary == null || errorSummary.isBlank()) {
            return "UNKNOWN_ERROR";
        }
        if (errorSummary.length() <= MAX_ERROR_LENGTH) {
            return errorSummary;
        }
        return errorSummary.substring(0, MAX_ERROR_LENGTH);
    }
}
