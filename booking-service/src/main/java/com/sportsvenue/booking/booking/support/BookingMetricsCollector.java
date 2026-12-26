package com.sportsvenue.booking.booking.support;

import com.sportsvenue.booking.booking.constant.CompensationTaskStatus;
import com.sportsvenue.booking.booking.mapper.BookingCompensationTaskMapper;
import com.sportsvenue.booking.booking.mapper.BookingCompensationTaskMapper.TaskStatusCount;
import com.sportsvenue.booking.inbox.constant.InboxProcessStatus;
import com.sportsvenue.booking.inbox.mapper.MessageInboxMapper;
import com.sportsvenue.booking.inbox.mapper.MessageInboxMapper.InboxStatusCount;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 预约补偿任务与消息收件箱积压监控指标采集器：
 * 后台每 30 秒聚合刷新内存计数器，供 Actuator {@code /actuator/metrics} 零 SQL 实时读取。
 */
@Component
public class BookingMetricsCollector {

    private static final Logger log = LoggerFactory.getLogger(BookingMetricsCollector.class);

    private final BookingCompensationTaskMapper compensationTaskMapper;
    private final MessageInboxMapper messageInboxMapper;
    private final Map<String, AtomicLong> compensationBacklog;
    private final Map<String, AtomicLong> inboxBacklog;

    public BookingMetricsCollector(
            BookingCompensationTaskMapper compensationTaskMapper,
            MessageInboxMapper messageInboxMapper,
            MeterRegistry meterRegistry
    ) {
        this.compensationTaskMapper = compensationTaskMapper;
        this.messageInboxMapper = messageInboxMapper;
        this.compensationBacklog = Map.of(
                CompensationTaskStatus.PENDING, new AtomicLong(0L),
                CompensationTaskStatus.RETRYING, new AtomicLong(0L),
                CompensationTaskStatus.DEAD, new AtomicLong(0L)
        );
        this.inboxBacklog = Map.of(
                InboxProcessStatus.PROCESSING, new AtomicLong(0L),
                InboxProcessStatus.RETRY, new AtomicLong(0L)
        );

        compensationBacklog.forEach((status, gaugeValue) ->
                Gauge.builder("sportsvenue.booking.compensation.backlog", gaugeValue, AtomicLong::get)
                        .description("预约补偿任务按状态统计的积压/死信数量")
                        .tag("status", status)
                        .register(meterRegistry)
        );
        inboxBacklog.forEach((status, gaugeValue) ->
                Gauge.builder("sportsvenue.booking.inbox.backlog", gaugeValue, AtomicLong::get)
                        .description("预约消息收件箱按状态统计的未完成数量")
                        .tag("status", status)
                        .register(meterRegistry)
        );
    }

    @Scheduled(fixedDelay = 30_000L, initialDelay = 5_000L)
    public void refreshBacklogMetrics() {
        refreshCompensationBacklog();
        refreshInboxBacklog();
    }

    private void refreshCompensationBacklog() {
        try {
            List<TaskStatusCount> rows = compensationTaskMapper.countBacklogByStatus();
            compensationBacklog.values().forEach(counter -> counter.set(0L));
            for (TaskStatusCount row : rows) {
                AtomicLong target = compensationBacklog.get(row.status());
                if (target != null) {
                    target.set(Math.max(0L, row.count()));
                }
            }
        } catch (DataAccessException ex) {
            log.warn("刷新预约补偿积压指标失败，错误类型={}", ex.getClass().getSimpleName());
        }
    }

    private void refreshInboxBacklog() {
        try {
            List<InboxStatusCount> rows = messageInboxMapper.countBacklogByStatus();
            inboxBacklog.values().forEach(counter -> counter.set(0L));
            for (InboxStatusCount row : rows) {
                AtomicLong target = inboxBacklog.get(row.status());
                if (target != null) {
                    target.set(Math.max(0L, row.count()));
                }
            }
        } catch (DataAccessException ex) {
            log.warn("刷新预约收件箱积压指标失败，错误类型={}", ex.getClass().getSimpleName());
        }
    }
}
