package com.sportsvenue.order.order.service;

import com.sportsvenue.order.config.OrderCleanupProperties;
import com.sportsvenue.order.order.mapper.OrderIdempotencyMapper;
import com.sportsvenue.order.outbox.mapper.MessageOutboxMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.function.IntSupplier;

/**
 * 订单历史幂等表与发件箱定时分批清理服务：
 * 1) 仅清理已过期终态（SUCCEEDED/FAILED）的 {@code order_idempotency}，严禁删除 PROCESSING 记录；
 * 2) 仅清理已投递完成（SENT）且超过保留天数的 {@code message_outbox}，严禁删除待投递或 DEAD 死信记录；
 * 3) 每次按小批量有界循环执行，避免长事务与大锁抖动。
 */
@Service
@EnableConfigurationProperties(OrderCleanupProperties.class)
public class OrderHistoryCleanupService {

    private static final Logger log = LoggerFactory.getLogger(OrderHistoryCleanupService.class);

    private final OrderIdempotencyMapper orderIdempotencyMapper;
    private final MessageOutboxMapper messageOutboxMapper;
    private final OrderCleanupProperties properties;
    private final Clock clock;
    private final Counter idempotencyDeletedCounter;
    private final Counter outboxDeletedCounter;

    public OrderHistoryCleanupService(
            OrderIdempotencyMapper orderIdempotencyMapper,
            MessageOutboxMapper messageOutboxMapper,
            OrderCleanupProperties properties,
            Clock applicationClock,
            MeterRegistry meterRegistry
    ) {
        this.orderIdempotencyMapper = orderIdempotencyMapper;
        this.messageOutboxMapper = messageOutboxMapper;
        this.properties = properties;
        this.clock = applicationClock;
        this.idempotencyDeletedCounter = Counter.builder("sportsvenue.order.cleanup.deleted")
                .description("已清理的订单域历史记录累计行数")
                .tag("table", "order_idempotency")
                .register(meterRegistry);
        this.outboxDeletedCounter = Counter.builder("sportsvenue.order.cleanup.deleted")
                .description("已清理的订单域历史记录累计行数")
                .tag("table", "message_outbox")
                .register(meterRegistry);
    }

    @Scheduled(
            fixedDelayString = "${order.cleanup.fixed-delay-ms:3600000}",
            initialDelayString = "${order.cleanup.initial-delay-ms:60000}"
    )
    public void cleanupExpiredHistory() {
        if (!properties.isEnabled()) {
            return;
        }
        int batchSize = Math.max(1, properties.getBatchSize());
        int maxBatches = Math.max(1, properties.getMaxBatchesPerRun());
        LocalDateTime nowUtc = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        LocalDateTime outboxCutoffUtc = nowUtc.minusDays(Math.max(1, properties.getOutboxRetentionDays()));

        long deletedIdempotency = deleteInBoundedBatches(
                "order_idempotency",
                batchSize,
                maxBatches,
                () -> orderIdempotencyMapper.deleteExpiredTerminalBatch(nowUtc, batchSize)
        );
        if (deletedIdempotency > 0L) {
            idempotencyDeletedCounter.increment(deletedIdempotency);
        }

        long deletedOutbox = deleteInBoundedBatches(
                "message_outbox",
                batchSize,
                maxBatches,
                () -> messageOutboxMapper.deleteSentBeforeBatch(outboxCutoffUtc, batchSize)
        );
        if (deletedOutbox > 0L) {
            outboxDeletedCounter.increment(deletedOutbox);
        }

        if (deletedIdempotency > 0L || deletedOutbox > 0L) {
            log.info("订单历史表定时清理完成：order_idempotency={} 行，message_outbox={} 行",
                    deletedIdempotency, deletedOutbox);
        }
    }

    private long deleteInBoundedBatches(
            String tableName,
            int batchSize,
            int maxBatches,
            IntSupplier batchDeleter
    ) {
        long totalDeleted = 0L;
        for (int batch = 0; batch < maxBatches; batch++) {
            final int deleted;
            try {
                deleted = batchDeleter.getAsInt();
            } catch (DataAccessException ex) {
                log.warn("定时清理历史表失败，table={}，错误类型={}", tableName, ex.getClass().getSimpleName());
                break;
            }
            if (deleted <= 0) {
                break;
            }
            totalDeleted += deleted;
            if (deleted < batchSize) {
                break;
            }
        }
        return totalDeleted;
    }
}
