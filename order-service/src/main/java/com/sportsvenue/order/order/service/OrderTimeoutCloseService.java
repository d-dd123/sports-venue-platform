package com.sportsvenue.order.order.service;

import com.sportsvenue.order.config.OrderTimeoutProperties;
import com.sportsvenue.order.order.constant.OrderCloseReason;
import com.sportsvenue.order.order.constant.OrderStatus;
import com.sportsvenue.order.order.entity.OrderEntity;
import com.sportsvenue.order.order.mapper.OrderMapper;
import com.sportsvenue.order.outbox.service.OrderOutboxService;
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

/**
 * 订单定时超时关单服务：通过 MySQL 8 FOR UPDATE SKIP LOCKED 逐单短事务领单关闭已过 15 分钟支付截止时间的 PENDING_PAYMENT 订单，
 * 在行锁事务内原子关闭为 CLOSED(TIMEOUT) 并同事务落库 OrderClosed Outbox 事件，支持多实例无争抢横向扩展。
 */
@Service
public class OrderTimeoutCloseService {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutCloseService.class);

    private final OrderMapper orderMapper;
    private final OrderOutboxService orderOutboxService;
    private final OrderTimeoutProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public OrderTimeoutCloseService(
            OrderMapper orderMapper,
            OrderOutboxService orderOutboxService,
            OrderTimeoutProperties properties,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.orderMapper = orderMapper;
        this.orderOutboxService = orderOutboxService;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
    }

    @Scheduled(fixedDelayString = "${order.timeout.scan-interval-ms:5000}")
    public void scheduledCloseExpiredOrders() {
        if (!properties.isEnabled()) {
            return;
        }
        closeExpiredOrders();
    }

    /**
     * 通过 FOR UPDATE SKIP LOCKED 逐单短事务关闭当前已到期未支付订单，返回本批次成功关单数量。
     */
    public int closeExpiredOrders() {
        int batchSize = Math.max(1, properties.getBatchSize());
        int closedCount = 0;

        for (int i = 0; i < batchSize; i++) {
            try {
                CloseStepOutcome outcome = transactionTemplate.execute(status -> closeNextExpiredOrder());
                if (outcome == null || outcome == CloseStepOutcome.NO_MORE) {
                    break;
                }
                if (outcome == CloseStepOutcome.CLOSED) {
                    closedCount++;
                }
            } catch (Exception ex) {
                log.error("订单定时超时关单处理失败，终止本轮扫描等待下次调度", ex);
                break;
            }
        }
        if (closedCount > 0) {
            log.info("订单定时超时关单批次完成：closed={}", closedCount);
        }
        return closedCount;
    }

    private CloseStepOutcome closeNextExpiredOrder() {
        LocalDateTime closeTimeUtc = currentUtcTime();
        OrderEntity order = orderMapper.findNextExpiredPendingOrderForUpdateSkipLocked(closeTimeUtc);
        if (order == null) {
            return CloseStepOutcome.NO_MORE;
        }
        if (!OrderStatus.PENDING_PAYMENT.equals(order.getOrderStatus())
                || closeTimeUtc.isBefore(order.getPaymentDeadline())) {
            return CloseStepOutcome.SKIPPED;
        }

        int updatedRows = orderMapper.markClosedByTimeout(order.getOrderId(), order.getVersion(), closeTimeUtc);
        if (updatedRows != 1) {
            return CloseStepOutcome.SKIPPED;
        }
        orderOutboxService.saveOrderClosedEvent(
                order.getOrderId(),
                order.getOrderNo(),
                order.getBookingId(),
                order.getUserId(),
                OrderCloseReason.TIMEOUT,
                order.getVersion() + 1L,
                closeTimeUtc
        );
        return CloseStepOutcome.CLOSED;
    }

    private enum CloseStepOutcome {
        CLOSED,
        SKIPPED,
        NO_MORE
    }

    private LocalDateTime currentUtcTime() {
        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        return LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
    }
}
