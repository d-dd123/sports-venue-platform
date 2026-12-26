package com.sportsvenue.order.outbox.support;

import com.sportsvenue.order.outbox.constant.OutboxPublishStatus;
import com.sportsvenue.order.outbox.mapper.MessageOutboxMapper;
import com.sportsvenue.order.outbox.mapper.MessageOutboxMapper.OutboxStatusCount;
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
 * 订单事件发件箱（Outbox）积压与死信监控指标采集器：
 * 后台每 30 秒聚合刷新内存计数器，供 Actuator {@code /actuator/metrics} 零 SQL 实时读取。
 */
@Component
public class OrderMetricsCollector {

    private static final Logger log = LoggerFactory.getLogger(OrderMetricsCollector.class);

    private final MessageOutboxMapper messageOutboxMapper;
    private final Map<String, AtomicLong> outboxBacklog;

    public OrderMetricsCollector(
            MessageOutboxMapper messageOutboxMapper,
            MeterRegistry meterRegistry
    ) {
        this.messageOutboxMapper = messageOutboxMapper;
        this.outboxBacklog = Map.of(
                OutboxPublishStatus.PENDING, new AtomicLong(0L),
                OutboxPublishStatus.SENDING, new AtomicLong(0L),
                OutboxPublishStatus.RETRY, new AtomicLong(0L),
                OutboxPublishStatus.DEAD, new AtomicLong(0L)
        );
        outboxBacklog.forEach((status, gaugeValue) ->
                Gauge.builder("sportsvenue.order.outbox.backlog", gaugeValue, AtomicLong::get)
                        .description("订单发件箱按状态统计的待投递/死信数量")
                        .tag("status", status)
                        .register(meterRegistry)
        );
    }

    @Scheduled(fixedDelay = 30_000L, initialDelay = 5_000L)
    public void refreshBacklogMetrics() {
        try {
            List<OutboxStatusCount> rows = messageOutboxMapper.countBacklogByStatus();
            outboxBacklog.values().forEach(counter -> counter.set(0L));
            for (OutboxStatusCount row : rows) {
                AtomicLong target = outboxBacklog.get(row.status());
                if (target != null) {
                    target.set(Math.max(0L, row.count()));
                }
            }
        } catch (DataAccessException ex) {
            log.warn("刷新订单发件箱积压指标失败，错误类型={}", ex.getClass().getSimpleName());
        }
    }
}
