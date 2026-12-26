package com.sportsvenue.booking.booking.service;

import com.sportsvenue.booking.booking.mapper.BookingIdempotencyMapper;
import com.sportsvenue.booking.config.BookingCleanupProperties;
import com.sportsvenue.booking.inbox.mapper.MessageInboxMapper;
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
 * 预约历史幂等表与收件箱定时分批清理服务：
 * 1) 仅清理已过期终态（SUCCEEDED/FAILED）的 {@code booking_idempotency}，严禁删除进行中或待补偿记录；
 * 2) 仅清理已完成（DONE）且超过保留天数的 {@code message_inbox}，严禁删除处理中或重试记录；
 * 3) 每次按小批量有界循环执行，避免长事务与大锁抖动。
 */
@Service
@EnableConfigurationProperties(BookingCleanupProperties.class)
public class BookingHistoryCleanupService {

    private static final Logger log = LoggerFactory.getLogger(BookingHistoryCleanupService.class);

    private final BookingIdempotencyMapper bookingIdempotencyMapper;
    private final MessageInboxMapper messageInboxMapper;
    private final BookingCleanupProperties properties;
    private final Clock clock;
    private final Counter idempotencyDeletedCounter;
    private final Counter inboxDeletedCounter;

    public BookingHistoryCleanupService(
            BookingIdempotencyMapper bookingIdempotencyMapper,
            MessageInboxMapper messageInboxMapper,
            BookingCleanupProperties properties,
            Clock applicationClock,
            MeterRegistry meterRegistry
    ) {
        this.bookingIdempotencyMapper = bookingIdempotencyMapper;
        this.messageInboxMapper = messageInboxMapper;
        this.properties = properties;
        this.clock = applicationClock;
        this.idempotencyDeletedCounter = Counter.builder("sportsvenue.booking.cleanup.deleted")
                .description("已清理的预约域历史记录累计行数")
                .tag("table", "booking_idempotency")
                .register(meterRegistry);
        this.inboxDeletedCounter = Counter.builder("sportsvenue.booking.cleanup.deleted")
                .description("已清理的预约域历史记录累计行数")
                .tag("table", "message_inbox")
                .register(meterRegistry);
    }

    @Scheduled(
            fixedDelayString = "${booking.cleanup.fixed-delay-ms:3600000}",
            initialDelayString = "${booking.cleanup.initial-delay-ms:60000}"
    )
    public void cleanupExpiredHistory() {
        if (!properties.isEnabled()) {
            return;
        }
        int batchSize = Math.max(1, properties.getBatchSize());
        int maxBatches = Math.max(1, properties.getMaxBatchesPerRun());
        LocalDateTime nowUtc = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        LocalDateTime inboxCutoffUtc = nowUtc.minusDays(Math.max(1, properties.getInboxRetentionDays()));

        long deletedIdempotency = deleteInBoundedBatches(
                "booking_idempotency",
                batchSize,
                maxBatches,
                () -> bookingIdempotencyMapper.deleteExpiredTerminalBatch(nowUtc, batchSize)
        );
        if (deletedIdempotency > 0L) {
            idempotencyDeletedCounter.increment(deletedIdempotency);
        }

        long deletedInbox = deleteInBoundedBatches(
                "message_inbox",
                batchSize,
                maxBatches,
                () -> messageInboxMapper.deleteDoneBeforeBatch(inboxCutoffUtc, batchSize)
        );
        if (deletedInbox > 0L) {
            inboxDeletedCounter.increment(deletedInbox);
        }

        if (deletedIdempotency > 0L || deletedInbox > 0L) {
            log.info("预约历史表定时清理完成：booking_idempotency={} 行，message_inbox={} 行",
                    deletedIdempotency, deletedInbox);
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
