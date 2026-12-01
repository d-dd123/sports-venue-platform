package com.sportsvenue.booking.booking.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.sportsvenue.booking.booking.constant.BookingIdempotencyStatus;
import com.sportsvenue.booking.booking.constant.BookingStatus;
import com.sportsvenue.booking.booking.constant.CompensationTaskStatus;
import com.sportsvenue.booking.booking.constant.CompensationTaskType;
import com.sportsvenue.booking.booking.entity.BookingCompensationTaskEntity;
import com.sportsvenue.booking.booking.entity.BookingEntity;
import com.sportsvenue.booking.booking.mapper.BookingCompensationTaskMapper;
import com.sportsvenue.booking.booking.mapper.BookingIdempotencyMapper;
import com.sportsvenue.booking.booking.mapper.BookingMapper;
import com.sportsvenue.booking.booking.support.OrderServiceClient;
import com.sportsvenue.booking.booking.support.OrderServiceClient.OrderLookupOutcome;
import com.sportsvenue.booking.booking.support.OrderServiceClient.OrderStatusPayload;
import com.sportsvenue.booking.config.BookingCompensationProperties;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * 预约异步补偿与僵尸预约对账服务：
 * 1) 按指数退避执行 booking_compensation_task，主动反查 order-service 收敛未知建单与失步状态；
 * 2) 周期扫描超期未收敛的 ORDER_PENDING / 逾期 PENDING_PAYMENT 预约，兜底写入补偿任务。
 */
@Service
public class BookingCompensationService {

    private static final Logger log = LoggerFactory.getLogger(BookingCompensationService.class);
    private static final int BATCH_LIMIT = 20;
    private static final String ORDER_STATUS_PENDING_PAYMENT = "PENDING_PAYMENT";
    private static final String ORDER_STATUS_PAID = "PAID";
    private static final String ORDER_STATUS_CLOSED = "CLOSED";
    private static final String CLOSE_REASON_USER_CANCEL = "USER_CANCEL";
    private static final Set<String> TERMINAL_BOOKING_STATUSES = Set.of(
            BookingStatus.CONFIRMED,
            BookingStatus.CANCELLED,
            BookingStatus.EXPIRED,
            BookingStatus.CREATE_FAILED
    );

    private final BookingCompensationTaskMapper compensationTaskMapper;
    private final BookingMapper bookingMapper;
    private final BookingIdempotencyMapper bookingIdempotencyMapper;
    private final OccupancySlotMapper occupancySlotMapper;
    private final OrderServiceClient orderServiceClient;
    private final BookingCompensationProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public BookingCompensationService(
            BookingCompensationTaskMapper compensationTaskMapper,
            BookingMapper bookingMapper,
            BookingIdempotencyMapper bookingIdempotencyMapper,
            OccupancySlotMapper occupancySlotMapper,
            OrderServiceClient orderServiceClient,
            BookingCompensationProperties properties,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.compensationTaskMapper = compensationTaskMapper;
        this.bookingMapper = bookingMapper;
        this.bookingIdempotencyMapper = bookingIdempotencyMapper;
        this.occupancySlotMapper = occupancySlotMapper;
        this.orderServiceClient = orderServiceClient;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
    }

    /**
     * 定时捞取到期的补偿任务并执行收敛。
     */
    @Scheduled(fixedDelayString = "${booking.compensation.poll-interval-ms:5000}")
    public void processDueCompensationTasks() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime nowUtc = currentUtcMillis();
        final List<BookingCompensationTaskEntity> dueTasks;
        try {
            dueTasks = compensationTaskMapper.findDueTasks(nowUtc, BATCH_LIMIT);
        } catch (DataAccessException ex) {
            log.warn("查询到期预约补偿任务失败，error={}", ex.getClass().getSimpleName());
            return;
        }
        for (BookingCompensationTaskEntity task : dueTasks) {
            try {
                handleSingleTask(task);
            } catch (Exception ex) {
                log.error("执行预约补偿任务异常，taskId={}，bookingId={}", task.getTaskId(), task.getBookingId(), ex);
            }
        }
    }

    /**
     * 低频扫描长时间停留在中间态或已过截止时间的僵尸预约，写入去重补偿任务。
     */
    @Scheduled(fixedDelayString = "${booking.compensation.reconcile-interval-ms:30000}")
    public void reconcileStaleBookings() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime nowUtc = currentUtcMillis();
        LocalDateTime cutoffUtc = nowUtc.minusSeconds(Math.max(15L, properties.getStalePendingSeconds()));
        try {
            List<BookingEntity> staleOrderPending = bookingMapper.findStaleOrderPending(cutoffUtc, BATCH_LIMIT);
            for (BookingEntity booking : staleOrderPending) {
                enqueueTaskIgnore(
                        booking.getBookingId(),
                        booking.getOrderId(),
                        CompensationTaskType.RELEASE_HOLD,
                        "RECONCILE_ORDER_PENDING:" + booking.getBookingId(),
                        nowUtc
                );
            }

            List<BookingEntity> staleAfterHold = bookingMapper.findStaleUnresolvedAfterHold(cutoffUtc, BATCH_LIMIT);
            for (BookingEntity booking : staleAfterHold) {
                String taskType = BookingStatus.CONFIRMING.equals(booking.getBookingStatus())
                        ? CompensationTaskType.CONFIRM_PAID
                        : CompensationTaskType.RELEASE_CLOSED;
                enqueueTaskIgnore(
                        booking.getBookingId(),
                        booking.getOrderId(),
                        taskType,
                        "RECONCILE_AFTER_HOLD:" + booking.getBookingId(),
                        nowUtc
                );
            }
        } catch (DataAccessException ex) {
            log.warn("僵尸预约定时对账扫描失败，error={}", ex.getClass().getSimpleName());
        }
    }

    private void handleSingleTask(BookingCompensationTaskEntity task) {
        LocalDateTime nowUtc = currentUtcMillis();
        BookingEntity booking = bookingMapper.selectById(task.getBookingId());
        if (booking == null || TERMINAL_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            compensationTaskMapper.markDone(task.getTaskId(), booking == null ? null : booking.getOrderId(), nowUtc);
            return;
        }

        OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(booking.getBookingId());
        switch (lookup) {
            case OrderLookupOutcome.Found found -> convergeWithOrder(task, booking, found.order(), nowUtc);
            case OrderLookupOutcome.NotFound ignored -> convergeOrderNotFound(task, booking, nowUtc);
            case OrderLookupOutcome.Unavailable unavailable -> scheduleRetryOrDead(task, unavailable.errorCode(), nowUtc);
        }
    }

    private void convergeWithOrder(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            OrderStatusPayload order,
            LocalDateTime nowUtc
    ) {
        Long orderId = Long.parseLong(order.orderId());
        switch (order.orderStatus()) {
            case ORDER_STATUS_PENDING_PAYMENT -> {
                LocalDateTime deadlineUtc = LocalDateTime.ofInstant(order.paymentDeadline(), ZoneOffset.UTC);
                transactionTemplate.executeWithoutResult(status -> {
                    bookingMapper.markPendingPayment(booking.getBookingId(), orderId, deadlineUtc, nowUtc);
                    occupancySlotMapper.updateHoldExpiresAtByBookingId(booking.getBookingId(), deadlineUtc, nowUtc);
                    bookingIdempotencyMapper.updateCompensatingByBookingId(
                            booking.getBookingId(),
                            BookingIdempotencyStatus.SUCCEEDED,
                            "SUCCESS",
                            nowUtc
                    );
                    compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
                });
            }
            case ORDER_STATUS_PAID -> {
                Boolean confirmed = transactionTemplate.execute(status -> {
                    occupancySlotMapper.confirmHeldSlotsByBookingId(booking.getBookingId(), nowUtc);
                    int confirmedCount = occupancySlotMapper.countConfirmedByBookingId(booking.getBookingId());
                    if (confirmedCount != booking.getSlotCount()) {
                        bookingMapper.markConfirming(booking.getBookingId(), orderId, nowUtc);
                        return false;
                    }
                    bookingMapper.markTerminalOrConfirmed(
                            booking.getBookingId(),
                            orderId,
                            BookingStatus.CONFIRMED,
                            nowUtc
                    );
                    bookingIdempotencyMapper.updateCompensatingByBookingId(
                            booking.getBookingId(),
                            BookingIdempotencyStatus.SUCCEEDED,
                            "SUCCESS",
                            nowUtc
                    );
                    compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
                    return true;
                });
                if (!Boolean.TRUE.equals(confirmed)) {
                    log.error("订单已支付但占片确认数不一致，bookingId={}，expectedSlots={}",
                            booking.getBookingId(), booking.getSlotCount());
                    scheduleRetryOrDead(task, "OCCUPANCY_COUNT_MISMATCH", nowUtc);
                }
            }
            case ORDER_STATUS_CLOSED -> {
                String targetStatus = CLOSE_REASON_USER_CANCEL.equals(order.closeReason())
                        ? BookingStatus.CANCELLED
                        : BookingStatus.EXPIRED;
                transactionTemplate.executeWithoutResult(status -> {
                    occupancySlotMapper.deleteHeldOrReleasingByBookingId(booking.getBookingId());
                    bookingMapper.markTerminalOrConfirmed(booking.getBookingId(), orderId, targetStatus, nowUtc);
                    bookingIdempotencyMapper.updateCompensatingByBookingId(
                            booking.getBookingId(),
                            BookingIdempotencyStatus.SUCCEEDED,
                            targetStatus,
                            nowUtc
                    );
                    compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
                });
            }
            default -> scheduleRetryOrDead(task, "UNKNOWN_ORDER_STATUS", nowUtc);
        }
    }

    private void convergeOrderNotFound(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        LocalDateTime graceEndUtc = booking.getCreatedAt().plusSeconds(Math.max(5L, properties.getOrderCreateGraceSeconds()));
        if (nowUtc.isBefore(graceEndUtc)) {
            compensationTaskMapper.markRetry(
                    task.getTaskId(),
                    task.getAttemptCount(),
                    nowUtc.plusSeconds(5L),
                    "WAITING_ORDER_GRACE",
                    nowUtc
            );
            return;
        }

        if (BookingStatus.CREATING.equals(booking.getBookingStatus())
                || BookingStatus.ORDER_PENDING.equals(booking.getBookingStatus())) {
            transactionTemplate.executeWithoutResult(status -> {
                occupancySlotMapper.deleteHeldOrReleasingByBookingId(booking.getBookingId());
                bookingMapper.markCreateFailed(booking.getBookingId(), nowUtc);
                bookingIdempotencyMapper.updateCompensatingByBookingId(
                        booking.getBookingId(),
                        BookingIdempotencyStatus.FAILED,
                        "ORDER_NOT_CREATED",
                        nowUtc
                );
                compensationTaskMapper.markDone(task.getTaskId(), null, nowUtc);
            });
            return;
        }

        compensationTaskMapper.markDone(task.getTaskId(), booking.getOrderId(), nowUtc);
    }

    private void scheduleRetryOrDead(
            BookingCompensationTaskEntity task,
            String errorCode,
            LocalDateTime nowUtc
    ) {
        int nextAttempt = (task.getAttemptCount() == null ? 0 : task.getAttemptCount()) + 1;
        String truncatedError = truncateErrorCode(errorCode);
        if (nextAttempt >= Math.max(1, properties.getMaxAttempts())) {
            compensationTaskMapper.markDead(task.getTaskId(), nextAttempt, truncatedError, nowUtc);
            log.error("预约补偿任务达到最大重试次数转入 DEAD，taskId={}，bookingId={}，errorCode={}",
                    task.getTaskId(), task.getBookingId(), truncatedError);
            return;
        }
        long delaySeconds = Math.min(300L, 5L * (1L << Math.min(6, nextAttempt - 1)));
        compensationTaskMapper.markRetry(
                task.getTaskId(),
                nextAttempt,
                nowUtc.plusSeconds(delaySeconds),
                truncatedError,
                nowUtc
        );
    }

    private void enqueueTaskIgnore(
            Long bookingId,
            Long orderId,
            String taskType,
            String sourceEventId,
            LocalDateTime nowUtc
    ) {
        BookingCompensationTaskEntity task = new BookingCompensationTaskEntity();
        task.setTaskId(IdWorker.getId());
        task.setBookingId(bookingId);
        task.setOrderId(orderId);
        task.setTaskType(taskType);
        task.setSourceEventId(sourceEventId);
        task.setTaskStatus(CompensationTaskStatus.PENDING);
        task.setAttemptCount(0);
        task.setNextAttemptAt(nowUtc);
        task.setLastErrorCode(null);
        task.setCreatedAt(nowUtc);
        task.setUpdatedAt(nowUtc);
        compensationTaskMapper.insertIgnore(task);
    }

    private LocalDateTime currentUtcMillis() {
        return LocalDateTime.ofInstant(Instant.now(clock).truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
    }

    private String truncateErrorCode(String errorCode) {
        if (errorCode == null || errorCode.isBlank()) {
            return null;
        }
        String trimmed = errorCode.trim();
        return trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64);
    }
}
