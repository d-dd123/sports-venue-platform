package com.sportsvenue.order.outbox.service;

import com.sportsvenue.order.config.OrderRocketMqProperties;
import com.sportsvenue.order.outbox.constant.OutboxPublishStatus;
import com.sportsvenue.order.outbox.entity.MessageOutboxEntity;
import com.sportsvenue.order.outbox.mapper.MessageOutboxMapper;
import com.sportsvenue.order.outbox.support.OrderEventRocketMqProducer;
import jakarta.annotation.PreDestroy;
import org.apache.rocketmq.client.producer.SendResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * order-service 本地事件发件箱投递服务：
 * 1) 事务提交后支持异步即时尝试投递（有界队列，满载丢弃由轮询兜底）；
 * 2) 定时回收超时 SENDING 租约（递增 attempt_count 并按上限转 DEAD）与多批 drain 投递；
 * 3) 以租约截止时间 next_attempt_at 作为 Fencing 条件防止多实例旧租约覆盖新租约。
 */
@Service
public class OrderOutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OrderOutboxRelayService.class);
    private static final int MAX_ERROR_LENGTH = 500;
    private static final long MAX_BACKOFF_SECONDS = 300L;
    private static final int ASYNC_QUEUE_CAPACITY = 256;

    private final MessageOutboxMapper messageOutboxMapper;
    private final OrderEventRocketMqProducer producer;
    private final OrderRocketMqProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final ExecutorService asyncRelayExecutor;

    public OrderOutboxRelayService(
            MessageOutboxMapper messageOutboxMapper,
            OrderEventRocketMqProducer producer,
            OrderRocketMqProperties properties,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.messageOutboxMapper = messageOutboxMapper;
        this.producer = producer;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
        AtomicInteger threadSeq = new AtomicInteger(1);
        this.asyncRelayExecutor = new ThreadPoolExecutor(
                1,
                2,
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(ASYNC_QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable, "order-outbox-async-relay-" + threadSeq.getAndIncrement());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.DiscardPolicy()
        );
    }

    @PreDestroy
    public void shutdownAsyncRelayExecutor() {
        asyncRelayExecutor.shutdown();
        try {
            if (!asyncRelayExecutor.awaitTermination(5L, TimeUnit.SECONDS)) {
                asyncRelayExecutor.shutdownNow();
            }
        } catch (InterruptedException ex) {
            asyncRelayExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 事务提交后非阻塞唤醒单条事件投递；队列满时静默降级为定时轮询兜底。
     */
    public void requestAsyncPublish(String eventId) {
        if (!properties.isEnabled() || eventId == null || eventId.isBlank() || asyncRelayExecutor.isShutdown()) {
            return;
        }
        asyncRelayExecutor.execute(() -> {
            try {
                claimAndDeliverEvent(eventId, Math.max(10L, properties.getSendingTimeoutSeconds()));
            } catch (Exception ex) {
                log.warn("事务提交后异步投递 Outbox 事件失败（将由定时轮询兜底）：eventId={}", eventId, ex);
            }
        });
    }

    @Scheduled(fixedDelayString = "${order.rocketmq.poll-interval-ms:2000}")
    public void scheduledPublishDueEvents() {
        if (!properties.isEnabled()) {
            return;
        }
        publishDueEvents();
    }

    /**
     * 恢复超时 SENDING 租约并连续 drain 投递到期 Outbox 事件，返回本次投递成功数量。
     */
    public int publishDueEvents() {
        LocalDateTime nowUtc = currentUtcTime();
        int maxAttempts = Math.max(1, properties.getMaxAttempts());
        try {
            int recovered = messageOutboxMapper.recoverStuckSending(nowUtc, maxAttempts);
            if (recovered > 0) {
                log.warn("恢复超时未完成的 Outbox SENDING 事件（已递增尝试次数并按上限转 DEAD）：count={}", recovered);
            }
        } catch (Exception ex) {
            log.warn("恢复 Outbox SENDING 租约失败", ex);
        }

        int batchSize = Math.max(1, properties.getBatchSize());
        int maxBatches = Math.max(1, properties.getMaxBatchesPerRun());
        long leaseSeconds = Math.max(10L, properties.getSendingTimeoutSeconds());
        int totalSentCount = 0;

        for (int batch = 0; batch < maxBatches; batch++) {
            ClaimedBatch claimedBatch = claimDueBatch(batchSize, leaseSeconds);
            if (claimedBatch.events().isEmpty()) {
                break;
            }

            for (MessageOutboxEntity event : claimedBatch.events()) {
                if (deliverSingleEvent(event, claimedBatch.leaseUntilUtc())) {
                    totalSentCount++;
                }
            }

            if (claimedBatch.scannedCount() < batchSize) {
                break;
            }
        }
        return totalSentCount;
    }

    private ClaimedBatch claimDueBatch(int batchSize, long leaseSeconds) {
        LocalDateTime claimTime = currentUtcTime();
        LocalDateTime leaseUntilUtc = claimTime.plusSeconds(leaseSeconds);
        ClaimedBatch batch = transactionTemplate.execute(status -> {
            List<MessageOutboxEntity> candidates =
                    messageOutboxMapper.findDueEventsForUpdateSkipLocked(claimTime, batchSize);
            if (candidates.isEmpty()) {
                return new ClaimedBatch(0, leaseUntilUtc, Collections.emptyList());
            }
            List<MessageOutboxEntity> claimed = new ArrayList<>(candidates.size());
            for (MessageOutboxEntity candidate : candidates) {
                if (messageOutboxMapper.claimForSending(candidate.getEventId(), claimTime, leaseUntilUtc) == 1) {
                    candidate.setPublishStatus(OutboxPublishStatus.SENDING);
                    candidate.setNextAttemptAt(leaseUntilUtc);
                    claimed.add(candidate);
                }
            }
            return new ClaimedBatch(candidates.size(), leaseUntilUtc, claimed);
        });
        return batch == null ? new ClaimedBatch(0, leaseUntilUtc, Collections.emptyList()) : batch;
    }

    private ClaimDeliverOutcome claimAndDeliverEvent(String eventId, long leaseSeconds) {
        LocalDateTime claimTime = currentUtcTime();
        LocalDateTime leaseUntilUtc = claimTime.plusSeconds(leaseSeconds);
        int claimed = messageOutboxMapper.claimForSending(eventId, claimTime, leaseUntilUtc);
        if (claimed != 1) {
            return ClaimDeliverOutcome.NOT_CLAIMED;
        }
        MessageOutboxEntity event = messageOutboxMapper.selectById(eventId);
        if (event == null
                || !OutboxPublishStatus.SENDING.equals(event.getPublishStatus())
                || !leaseUntilUtc.equals(event.getNextAttemptAt())) {
            log.warn("Outbox 事件租约在投递前已变更，跳过投递：eventId={}", eventId);
            return ClaimDeliverOutcome.CLAIMED_NOT_SENT;
        }
        boolean sent = deliverSingleEvent(event, leaseUntilUtc);
        return sent ? ClaimDeliverOutcome.CLAIMED_AND_SENT : ClaimDeliverOutcome.CLAIMED_NOT_SENT;
    }

    private boolean deliverSingleEvent(MessageOutboxEntity event, LocalDateTime leaseUntilUtc) {
        int nextAttempt = (event.getAttemptCount() == null ? 0 : event.getAttemptCount()) + 1;
        try {
            SendResult result = producer.send(
                    event.getEventType(),
                    event.getEventId(),
                    event.getAggregateId(),
                    event.getPayload()
            );
            int updated = messageOutboxMapper.markSent(event.getEventId(), nextAttempt, leaseUntilUtc);
            if (updated != 1) {
                log.warn("订单事件已发送但 Outbox 租约已失效，跳过覆盖状态：eventId={}，msgId={}",
                        event.getEventId(), result.getMsgId());
                return false;
            }
            log.info("订单事件投递 RocketMQ 成功：eventId={}，eventType={}，msgId={}",
                    event.getEventId(), event.getEventType(), result.getMsgId());
            return true;
        } catch (Exception ex) {
            String errorSummary = truncateError(ex);
            int maxAttempts = Math.max(1, properties.getMaxAttempts());
            if (nextAttempt >= maxAttempts) {
                int updated = messageOutboxMapper.markDead(event.getEventId(), nextAttempt, errorSummary, leaseUntilUtc);
                if (updated == 1) {
                    log.error("订单事件投递达到最大重试次数转入 DEAD：eventId={}，attempts={}，error={}",
                            event.getEventId(), nextAttempt, errorSummary);
                } else {
                    log.warn("订单事件投递失败但 Outbox 租约已失效，放弃标记 DEAD：eventId={}，error={}",
                            event.getEventId(), errorSummary);
                }
            } else {
                long backoffSeconds = Math.min(MAX_BACKOFF_SECONDS, 2L * (1L << Math.min(nextAttempt - 1, 8)));
                LocalDateTime nextAttemptAt = currentUtcTime().plusSeconds(backoffSeconds);
                int updated = messageOutboxMapper.markRetry(
                        event.getEventId(), nextAttempt, nextAttemptAt, errorSummary, leaseUntilUtc
                );
                if (updated == 1) {
                    log.warn("订单事件投递失败将重试：eventId={}，attempt={}，nextAttemptAt={}，error={}",
                            event.getEventId(), nextAttempt, nextAttemptAt, errorSummary);
                } else {
                    log.warn("订单事件投递失败但 Outbox 租约已失效，放弃标记 RETRY：eventId={}，error={}",
                            event.getEventId(), errorSummary);
                }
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

    private record ClaimedBatch(
            int scannedCount,
            LocalDateTime leaseUntilUtc,
            List<MessageOutboxEntity> events
    ) {
    }

    private record ClaimDeliverOutcome(boolean claimed, boolean sent) {
        private static final ClaimDeliverOutcome NOT_CLAIMED = new ClaimDeliverOutcome(false, false);
        private static final ClaimDeliverOutcome CLAIMED_NOT_SENT = new ClaimDeliverOutcome(true, false);
        private static final ClaimDeliverOutcome CLAIMED_AND_SENT = new ClaimDeliverOutcome(true, true);
    }
}
