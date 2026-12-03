package com.sportsvenue.order.outbox.service;

import com.sportsvenue.order.config.OrderRocketMqProperties;
import com.sportsvenue.order.outbox.entity.MessageOutboxEntity;
import com.sportsvenue.order.outbox.mapper.MessageOutboxMapper;
import com.sportsvenue.order.outbox.support.OrderEventRocketMqProducer;
import org.apache.rocketmq.client.producer.SendResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * order-service 本地事件发件箱定时投递服务：
 * 捞取 PENDING / 到期 RETRY 事件，租约占领为 SENDING 后在无事务外投递至 RocketMQ，
 * 成功置 SENT，失败按指数退避置 RETRY 或 DEAD。
 */
@Service
public class OrderOutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OrderOutboxRelayService.class);
    private static final int MAX_ERROR_LENGTH = 500;
    private static final long MAX_BACKOFF_SECONDS = 300L;

    private final MessageOutboxMapper messageOutboxMapper;
    private final OrderEventRocketMqProducer producer;
    private final OrderRocketMqProperties properties;
    private final Clock clock;

    public OrderOutboxRelayService(
            MessageOutboxMapper messageOutboxMapper,
            OrderEventRocketMqProducer producer,
            OrderRocketMqProperties properties,
            Clock applicationClock
    ) {
        this.messageOutboxMapper = messageOutboxMapper;
        this.producer = producer;
        this.properties = properties;
        this.clock = applicationClock;
    }

    @Scheduled(fixedDelayString = "${order.rocketmq.poll-interval-ms:2000}")
    public void scheduledPublishDueEvents() {
        if (!properties.isEnabled()) {
            return;
        }
        publishDueEvents();
    }

    /**
     * 恢复超时 SENDING 租约并投递到期 Outbox 事件，返回本次投递成功数量。
     */
    public int publishDueEvents() {
        LocalDateTime nowUtc = currentUtcTime();
        try {
            int recovered = messageOutboxMapper.recoverStuckSending(nowUtc);
            if (recovered > 0) {
                log.warn("恢复超时未完成的 Outbox SENDING 事件：count={}", recovered);
            }
        } catch (Exception ex) {
            log.warn("恢复 Outbox SENDING 租约失败", ex);
        }

        int batchSize = Math.max(1, properties.getBatchSize());
        List<String> dueEventIds = messageOutboxMapper.findDueEventIds(nowUtc, batchSize);
        if (dueEventIds.isEmpty()) {
            return 0;
        }

        long leaseSeconds = Math.max(10L, properties.getSendingTimeoutSeconds());
        int sentCount = 0;
        for (String eventId : dueEventIds) {
            LocalDateTime claimTime = currentUtcTime();
            int claimed = messageOutboxMapper.claimForSending(
                    eventId,
                    claimTime,
                    claimTime.plusSeconds(leaseSeconds)
            );
            if (claimed != 1) {
                continue;
            }
            MessageOutboxEntity event = messageOutboxMapper.selectById(eventId);
            if (event == null) {
                continue;
            }
            if (deliverSingleEvent(event)) {
                sentCount++;
            }
        }
        return sentCount;
    }

    private boolean deliverSingleEvent(MessageOutboxEntity event) {
        int nextAttempt = (event.getAttemptCount() == null ? 0 : event.getAttemptCount()) + 1;
        try {
            SendResult result = producer.send(event.getEventType(), event.getEventId(), event.getPayload());
            messageOutboxMapper.markSent(event.getEventId(), nextAttempt);
            log.info("订单事件投递 RocketMQ 成功：eventId={}，eventType={}，msgId={}",
                    event.getEventId(), event.getEventType(), result.getMsgId());
            return true;
        } catch (Exception ex) {
            String errorSummary = truncateError(ex);
            int maxAttempts = Math.max(1, properties.getMaxAttempts());
            if (nextAttempt >= maxAttempts) {
                messageOutboxMapper.markDead(event.getEventId(), nextAttempt, errorSummary);
                log.error("订单事件投递达到最大重试次数转入 DEAD：eventId={}，attempts={}，error={}",
                        event.getEventId(), nextAttempt, errorSummary);
            } else {
                long backoffSeconds = Math.min(MAX_BACKOFF_SECONDS, 2L * (1L << Math.min(nextAttempt - 1, 8)));
                LocalDateTime nextAttemptAt = currentUtcTime().plusSeconds(backoffSeconds);
                messageOutboxMapper.markRetry(event.getEventId(), nextAttempt, nextAttemptAt, errorSummary);
                log.warn("订单事件投递失败将重试：eventId={}，attempt={}，nextAttemptAt={}，error={}",
                        event.getEventId(), nextAttempt, nextAttemptAt, errorSummary);
            }
            return false;
        }
    }

    private LocalDateTime currentUtcTime() {
        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        return LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
    }

    private String truncateError(Throwable ex) {
        String message = ex.getClass().getSimpleName()
                + (ex.getMessage() == null ? "" : ": " + ex.getMessage());
        if (message.length() <= MAX_ERROR_LENGTH) {
            return message;
        }
        return message.substring(0, MAX_ERROR_LENGTH);
    }
}
