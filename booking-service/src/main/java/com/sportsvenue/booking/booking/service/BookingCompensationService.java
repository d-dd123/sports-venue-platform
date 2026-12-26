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
import com.sportsvenue.booking.config.OrderServiceClientProperties;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import com.sportsvenue.booking.occupancy.support.OccupiedSlotCacheSupport;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 预约异步补偿与僵尸预约对账服务：
 * 1) 按任务类型分别收敛 ORDER_PENDING / PENDING_PAYMENT / CONFIRMING / RELEASING 四种中间状态；
 * 2) 周期按四类超时维度扫描僵尸预约并写入去重补偿任务，防止状态长期悬停。
 */
@Service
public class BookingCompensationService {

    private static final Logger log = LoggerFactory.getLogger(BookingCompensationService.class);
    private static final int BATCH_LIMIT = 20;
    private static final long MIN_GRACE_SECONDS = 30L;
    private static final long GRACE_RETRY_DELAY_SECONDS = 5L;
    private static final long CONFIRM_HANDOFF_DELAY_SECONDS = 5L;
    private static final String ORDER_STATUS_PENDING_PAYMENT = "PENDING_PAYMENT";
    private static final String ORDER_STATUS_PAID = "PAID";
    private static final String ORDER_STATUS_CLOSED = "CLOSED";
    private static final String ORDER_REFUND_STATUS_REFUNDED = "REFUNDED";
    private static final String ORDER_REFUND_STATUS_REFUNDING = "REFUNDING";
    private static final String ORDER_REFUND_STATUS_FAILED = "FAILED";
    private static final String CLOSE_REASON_USER_CANCEL = "USER_CANCEL";
    private static final String CLOSE_REASON_TIMEOUT = "TIMEOUT";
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
    private final OccupiedSlotCacheSupport occupiedSlotCacheSupport;
    private final OrderServiceClient orderServiceClient;
    private final BookingCompensationProperties properties;
    private final OrderServiceClientProperties orderServiceClientProperties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public BookingCompensationService(
            BookingCompensationTaskMapper compensationTaskMapper,
            BookingMapper bookingMapper,
            BookingIdempotencyMapper bookingIdempotencyMapper,
            OccupancySlotMapper occupancySlotMapper,
            OccupiedSlotCacheSupport occupiedSlotCacheSupport,
            OrderServiceClient orderServiceClient,
            BookingCompensationProperties properties,
            OrderServiceClientProperties orderServiceClientProperties,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.compensationTaskMapper = compensationTaskMapper;
        this.bookingMapper = bookingMapper;
        this.bookingIdempotencyMapper = bookingIdempotencyMapper;
        this.occupancySlotMapper = occupancySlotMapper;
        this.occupiedSlotCacheSupport = occupiedSlotCacheSupport;
        this.orderServiceClient = orderServiceClient;
        this.properties = properties;
        this.orderServiceClientProperties = orderServiceClientProperties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
    }

    /**
     * 定时占领到期补偿任务（短事务 SKIP LOCKED + 执行租约推进）并在事务外按类型分派收敛。
     */
    @Scheduled(fixedDelayString = "${booking.compensation.poll-interval-ms:5000}")
    public void processDueCompensationTasks() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime nowUtc = currentUtcMillis();
        final List<BookingCompensationTaskEntity> claimedTasks;
        try {
            claimedTasks = claimDueTasks(nowUtc, BATCH_LIMIT);
        } catch (DataAccessException ex) {
            log.warn("占领到期预约补偿任务失败，error={}", ex.getClass().getSimpleName());
            return;
        }
        for (BookingCompensationTaskEntity task : claimedTasks) {
            try {
                handleSingleTask(task);
            } catch (Exception ex) {
                log.error("执行预约补偿任务异常，taskId={}，bookingId={}", task.getTaskId(), task.getBookingId(), ex);
            }
        }
    }

    private List<BookingCompensationTaskEntity> claimDueTasks(LocalDateTime nowUtc, int limit) {
        long leaseSeconds = effectiveGraceSeconds(properties.getTaskLeaseSeconds());
        LocalDateTime leaseUntilUtc = nowUtc.plusSeconds(leaseSeconds);
        List<BookingCompensationTaskEntity> claimed = transactionTemplate.execute(status -> {
            List<BookingCompensationTaskEntity> candidates =
                    compensationTaskMapper.findDueTasksForUpdateSkipLocked(nowUtc, limit);
            if (candidates.isEmpty()) {
                return Collections.emptyList();
            }
            List<BookingCompensationTaskEntity> locked = new ArrayList<>(candidates.size());
            for (BookingCompensationTaskEntity candidate : candidates) {
                if (compensationTaskMapper.claimForExecution(candidate.getTaskId(), nowUtc, leaseUntilUtc) == 1) {
                    candidate.setTaskStatus(CompensationTaskStatus.RETRYING);
                    candidate.setNextAttemptAt(leaseUntilUtc);
                    candidate.setUpdatedAt(nowUtc);
                    locked.add(candidate);
                }
            }
            return locked;
        });
        return claimed == null ? Collections.emptyList() : claimed;
    }

    /**
     * 低频分四类扫描停留在中间态的僵尸预约，按阶段写入去重补偿任务。
     */
    @Scheduled(fixedDelayString = "${booking.compensation.reconcile-interval-ms:30000}")
    public void reconcileStaleBookings() {
        if (!properties.isEnabled()) {
            return;
        }
        LocalDateTime nowUtc = currentUtcMillis();
        LocalDateTime cutoffUtc = nowUtc.minusSeconds(Math.max(15L, properties.getStalePendingSeconds()));
        try {
            enqueueStaleBookings(
                    bookingMapper.findStaleOrderPending(cutoffUtc, BATCH_LIMIT),
                    CompensationTaskType.RECONCILE_ORDER_PENDING,
                    nowUtc
            );
            enqueueStaleBookings(
                    bookingMapper.findStalePendingPayment(cutoffUtc, BATCH_LIMIT),
                    CompensationTaskType.RECONCILE_PENDING_PAYMENT,
                    nowUtc
            );
            enqueueStaleBookings(
                    bookingMapper.findStaleConfirming(cutoffUtc, BATCH_LIMIT),
                    CompensationTaskType.RECONCILE_CONFIRMING,
                    nowUtc
            );
            enqueueStaleBookings(
                    bookingMapper.findStaleReleasing(cutoffUtc, BATCH_LIMIT),
                    CompensationTaskType.RECONCILE_RELEASING,
                    nowUtc
            );
            enqueueStaleBookings(
                    bookingMapper.findStaleCancelPending(cutoffUtc, BATCH_LIMIT),
                    CompensationTaskType.RECONCILE_CANCEL_PENDING,
                    nowUtc
            );
        } catch (DataAccessException ex) {
            log.warn("僵尸预约定时对账扫描失败，error={}", ex.getClass().getSimpleName());
        }
    }

    void handleSingleTask(BookingCompensationTaskEntity task) {
        LocalDateTime nowUtc = currentUtcMillis();
        BookingEntity booking = bookingMapper.selectById(task.getBookingId());
        if (booking == null || TERMINAL_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            compensationTaskMapper.markDone(task.getTaskId(), booking == null ? null : booking.getOrderId(), nowUtc);
            return;
        }
        if (isTaskObsoleteForStatus(task.getTaskType(), booking.getBookingStatus())) {
            compensationTaskMapper.markDone(task.getTaskId(), booking.getOrderId(), nowUtc);
            return;
        }

        switch (task.getTaskType()) {
            case CompensationTaskType.RECONCILE_ORDER_PENDING -> handleOrderPendingTask(task, booking, nowUtc);
            case CompensationTaskType.RECONCILE_PENDING_PAYMENT -> handlePendingPaymentTask(task, booking, nowUtc);
            case CompensationTaskType.RECONCILE_CONFIRMING -> handleConfirmingTask(task, booking, nowUtc);
            case CompensationTaskType.RECONCILE_RELEASING -> handleReleasingTask(task, booking, nowUtc);
            case CompensationTaskType.RECONCILE_CANCEL_PENDING -> handleCancelPendingTask(task, booking, nowUtc);
            default -> scheduleRetryOrDead(task, "UNKNOWN_TASK_TYPE", nowUtc);
        }
    }

    private void enqueueStaleBookings(List<BookingEntity> bookings, String taskType, LocalDateTime nowUtc) {
        for (BookingEntity booking : bookings) {
            String sourceEventId = CompensationTaskType.RECONCILE_CANCEL_PENDING.equals(taskType)
                    ? CompensationTaskType.cancelPendingSourceEventId(booking.getBookingId(), booking.getVersion())
                    : CompensationTaskType.sourceEventId(taskType, booking.getBookingId());
            enqueueTaskIgnore(
                    booking.getBookingId(),
                    booking.getOrderId(),
                    taskType,
                    sourceEventId,
                    nowUtc,
                    null,
                    nowUtc
            );
        }
    }

    private void handleOrderPendingTask(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (!BookingStatus.CREATING.equals(booking.getBookingStatus())
                && !BookingStatus.ORDER_PENDING.equals(booking.getBookingStatus())) {
            compensationTaskMapper.markDone(task.getTaskId(), booking.getOrderId(), nowUtc);
            return;
        }
        lookupAndConvergeWithOrder(task, booking, nowUtc);
    }

    private void handlePendingPaymentTask(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (!BookingStatus.PENDING_PAYMENT.equals(booking.getBookingStatus())) {
            scheduleRetryOrDead(task, "BOOKING_NOT_PENDING_PAYMENT", nowUtc);
            return;
        }
        lookupAndConvergeWithOrder(task, booking, nowUtc);
    }

    private void lookupAndConvergeWithOrder(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(booking.getBookingId());
        switch (lookup) {
            case OrderLookupOutcome.Found found -> convergeWithOrder(task, booking, found.order(), nowUtc);
            case OrderLookupOutcome.NotFound ignored -> convergeOrderNotFound(task, booking, nowUtc);
            case OrderLookupOutcome.Unavailable unavailable -> scheduleRetryOrDead(task, unavailable.errorCode(), nowUtc);
        }
    }

    /**
     * CONFIRMING 仅在已验证订单支付后才进入（由 bookingStatus=CONFIRMING 且 orderId 非空保证），直接补做本地时间片确认。
     */
    private void handleConfirmingTask(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (!BookingStatus.CONFIRMING.equals(booking.getBookingStatus())) {
            scheduleRetryOrDead(task, "BOOKING_NOT_CONFIRMING", nowUtc);
            return;
        }
        if (booking.getOrderId() == null) {
            log.error("预约处于 CONFIRMING 但缺少关联 orderId，bookingId={}，taskId={}",
                    booking.getBookingId(), task.getTaskId());
            scheduleRetryOrDead(task, "CONFIRMING_MISSING_ORDER_ID", nowUtc);
            return;
        }

        ConfirmOutcome outcome = transactionTemplate.execute(status -> {
            int updated = bookingMapper.markConfirmedByVersion(
                    booking.getBookingId(),
                    booking.getOrderId(),
                    BookingStatus.CONFIRMING,
                    booking.getVersion(),
                    nowUtc
            );
            if (updated == 0) {
                status.setRollbackOnly();
                return ConfirmOutcome.CONCURRENT_STATE_CHANGED;
            }
            occupancySlotMapper.confirmHeldSlotsByBookingId(booking.getBookingId(), nowUtc);
            int confirmedCount = occupancySlotMapper.countConfirmedByBookingId(booking.getBookingId());
            if (confirmedCount != booking.getSlotCount()) {
                status.setRollbackOnly();
                return ConfirmOutcome.SLOT_COUNT_MISMATCH;
            }
            bookingIdempotencyMapper.updateCompensatingByBookingId(
                    booking.getBookingId(),
                    BookingIdempotencyStatus.SUCCEEDED,
                    "SUCCESS",
                    nowUtc
            );
            compensationTaskMapper.markDone(task.getTaskId(), booking.getOrderId(), nowUtc);
            return ConfirmOutcome.CONFIRMED;
        });

        if (outcome == ConfirmOutcome.CONCURRENT_STATE_CHANGED) {
            handleConcurrentStateChange(task, nowUtc);
        } else if (outcome == ConfirmOutcome.SLOT_COUNT_MISMATCH) {
            log.error("CONFIRMING 本地占片确认数不一致并已回滚，bookingId={}，expectedSlots={}",
                    booking.getBookingId(), booking.getSlotCount());
            scheduleRetryOrDead(task, "OCCUPANCY_COUNT_MISMATCH", nowUtc);
        }
    }

    /**
     * RELEASING 本地未保存 closeReason，需按需反查 order-service 确认订单已 CLOSED 并读取权威关闭原因后再释放本地占用。
     */
    private void handleReleasingTask(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (!BookingStatus.RELEASING.equals(booking.getBookingStatus())) {
            scheduleRetryOrDead(task, "BOOKING_NOT_RELEASING", nowUtc);
            return;
        }
        OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(booking.getBookingId());
        switch (lookup) {
            case OrderLookupOutcome.Unavailable unavailable -> scheduleRetryOrDead(task, unavailable.errorCode(), nowUtc);
            case OrderLookupOutcome.NotFound ignored -> scheduleRetryOrDead(task, "ORDER_NOT_FOUND_FOR_RELEASING", nowUtc);
            case OrderLookupOutcome.Found found -> {
                OrderStatusPayload order = found.order();
                if (!ORDER_STATUS_CLOSED.equals(order.orderStatus())) {
                    log.error("预约处于 RELEASING 但订单尚未 CLOSED，拒绝释放，bookingId={}，orderStatus={}",
                            booking.getBookingId(), order.orderStatus());
                    scheduleRetryOrDead(task, "ORDER_NOT_CLOSED_FOR_RELEASING", nowUtc);
                    return;
                }
                Long orderId = parseOrderId(order.orderId());
                if (orderId == null) {
                    scheduleRetryOrDead(task, "INVALID_ORDER_ID", nowUtc);
                    return;
                }
                String targetStatus = resolveClosedTargetStatus(order.closeReason());
                if (targetStatus == null) {
                    scheduleRetryOrDead(task, "UNKNOWN_CLOSE_REASON", nowUtc);
                    return;
                }
                releaseClosedBooking(task, booking, orderId, targetStatus, nowUtc);
            }
        }
    }

    /**
     * CANCEL_PENDING 需反查 order-service 退款权威状态：
     * - 订单已 REFUNDED：推进 CANCELLED 并释放全部 occupancy_slot；
     * - 订单仍 PAID 且未退款（且过宽限期或退款失败）：恢复为 CONFIRMED，保持占片有效；
     * - 订单 REFUNDING 或通信失败：继续退避重试，绝不提前放片或回退。
     */
    private void handleCancelPendingTask(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (!BookingStatus.CANCEL_PENDING.equals(booking.getBookingStatus())) {
            compensationTaskMapper.markDone(task.getTaskId(), booking.getOrderId(), nowUtc);
            return;
        }
        OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(booking.getBookingId());
        switch (lookup) {
            case OrderLookupOutcome.Unavailable unavailable -> scheduleRetryOrDead(task, unavailable.errorCode(), nowUtc);
            case OrderLookupOutcome.NotFound ignored -> scheduleRetryOrDead(task, "ORDER_NOT_FOUND_FOR_CANCEL_PENDING", nowUtc);
            case OrderLookupOutcome.Found found -> {
                OrderStatusPayload order = found.order();
                Long orderId = parseOrderId(order.orderId());
                if (orderId == null) {
                    scheduleRetryOrDead(task, "INVALID_ORDER_ID", nowUtc);
                    return;
                }
                if (ORDER_REFUND_STATUS_REFUNDED.equals(order.refundStatus())) {
                    Boolean cancelled = transactionTemplate.execute(status -> {
                        int updated = bookingMapper.markCancelledByRefundVersion(
                                booking.getBookingId(),
                                orderId,
                                BookingStatus.CANCEL_PENDING,
                                booking.getVersion(),
                                nowUtc
                        );
                        if (updated == 0) {
                            status.setRollbackOnly();
                            return false;
                        }
                        List<LocalDateTime> releasedSlots =
                                occupancySlotMapper.findSlotStartsByBookingId(booking.getBookingId());
                        occupancySlotMapper.deleteAllByBookingIdAfterRefund(booking.getBookingId());
                        occupiedSlotCacheSupport.evictAfterCommit(booking.getCourtId(), releasedSlots);
                        bookingIdempotencyMapper.updateCompensatingByBookingId(
                                booking.getBookingId(),
                                BookingIdempotencyStatus.SUCCEEDED,
                                BookingStatus.CANCELLED,
                                nowUtc
                        );
                        compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
                        return true;
                    });
                    if (!Boolean.TRUE.equals(cancelled)) {
                        handleConcurrentStateChange(task, nowUtc);
                    }
                    return;
                }
                if (ORDER_REFUND_STATUS_REFUNDING.equals(order.refundStatus())) {
                    scheduleRetryOrDead(task, "ORDER_REFUND_IN_PROGRESS", nowUtc);
                    return;
                }
                if (ORDER_STATUS_PAID.equals(order.orderStatus())
                        && (order.refundStatus() == null || "NONE".equals(order.refundStatus())
                        || ORDER_REFUND_STATUS_FAILED.equals(order.refundStatus()))) {
                    LocalDateTime graceEndUtc = booking.getUpdatedAt()
                            .plusSeconds(effectiveGraceSeconds(properties.getOrderRefundGraceSeconds()));
                    if (!ORDER_REFUND_STATUS_FAILED.equals(order.refundStatus()) && nowUtc.isBefore(graceEndUtc)) {
                        int updated = compensationTaskMapper.markRetry(
                                task.getTaskId(),
                                safeAttemptCount(task),
                                nowUtc.plusSeconds(GRACE_RETRY_DELAY_SECONDS),
                                "WAITING_ORDER_REFUND_GRACE",
                                nowUtc,
                                task.getNextAttemptAt()
                        );
                        if (updated != 1) {
                            log.warn("预约补偿任务租约已变更，放弃宽限期延后写回，taskId={}，bookingId={}",
                                    task.getTaskId(), task.getBookingId());
                        }
                        return;
                    }
                    Boolean reverted = transactionTemplate.execute(status -> {
                        int updated = bookingMapper.revertCancelPendingToConfirmedByVersion(
                                booking.getBookingId(),
                                booking.getVersion(),
                                nowUtc
                        );
                        if (updated == 0) {
                            status.setRollbackOnly();
                            return false;
                        }
                        bookingIdempotencyMapper.updateCompensatingByBookingId(
                                booking.getBookingId(),
                                BookingIdempotencyStatus.FAILED,
                                "REFUND_NOT_COMPLETED",
                                nowUtc
                        );
                        compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
                        return true;
                    });
                    if (!Boolean.TRUE.equals(reverted)) {
                        handleConcurrentStateChange(task, nowUtc);
                    }
                    return;
                }
                scheduleRetryOrDead(task, "UNEXPECTED_ORDER_STATUS_FOR_CANCEL_PENDING", nowUtc);
            }
        }
    }

    private void convergeWithOrder(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            OrderStatusPayload order,
            LocalDateTime nowUtc
    ) {
        Long orderId = parseOrderId(order.orderId());
        if (orderId == null) {
            scheduleRetryOrDead(task, "INVALID_ORDER_ID", nowUtc);
            return;
        }

        switch (order.orderStatus()) {
            case ORDER_STATUS_PENDING_PAYMENT -> convergePendingPaymentOrder(task, booking, orderId, order, nowUtc);
            case ORDER_STATUS_PAID -> {
                if (ORDER_REFUND_STATUS_REFUNDED.equals(order.refundStatus())) {
                    releaseClosedBooking(task, booking, orderId, BookingStatus.CANCELLED, nowUtc);
                } else {
                    convergePaidOrder(task, booking, orderId, nowUtc);
                }
            }
            case ORDER_STATUS_CLOSED -> {
                String targetStatus = resolveClosedTargetStatus(order.closeReason());
                if (targetStatus == null) {
                    scheduleRetryOrDead(task, "UNKNOWN_CLOSE_REASON", nowUtc);
                    return;
                }
                releaseClosedBooking(task, booking, orderId, targetStatus, nowUtc);
            }
            default -> scheduleRetryOrDead(task, "UNKNOWN_ORDER_STATUS", nowUtc);
        }
    }

    private void convergePendingPaymentOrder(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            Long orderId,
            OrderStatusPayload order,
            LocalDateTime nowUtc
    ) {
        if (order.paymentDeadline() == null) {
            scheduleRetryOrDead(task, "MISSING_PAYMENT_DEADLINE", nowUtc);
            return;
        }
        LocalDateTime deadlineUtc = LocalDateTime.ofInstant(order.paymentDeadline(), ZoneOffset.UTC);

        if (CompensationTaskType.RECONCILE_ORDER_PENDING.equals(task.getTaskType())) {
            Boolean transitioned = transactionTemplate.execute(status -> {
                int updated = bookingMapper.markPendingPaymentByVersion(
                        booking.getBookingId(),
                        orderId,
                        deadlineUtc,
                        booking.getVersion(),
                        nowUtc
                );
                if (updated == 0) {
                    status.setRollbackOnly();
                    return false;
                }
                occupancySlotMapper.updateHoldExpiresAtByBookingId(booking.getBookingId(), deadlineUtc, nowUtc);
                bookingIdempotencyMapper.updateCompensatingByBookingId(
                        booking.getBookingId(),
                        BookingIdempotencyStatus.SUCCEEDED,
                        "SUCCESS",
                        nowUtc
                );
                compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
                return true;
            });
            if (!Boolean.TRUE.equals(transitioned)) {
                handleConcurrentStateChange(task, nowUtc);
            }
            return;
        }

        if (!Objects.equals(booking.getHoldExpiresAt(), deadlineUtc) || !Objects.equals(booking.getOrderId(), orderId)) {
            Boolean synced = transactionTemplate.execute(status -> {
                int updated = bookingMapper.syncPendingPaymentHoldExpiresAt(
                        booking.getBookingId(),
                        orderId,
                        deadlineUtc,
                        booking.getVersion(),
                        nowUtc
                );
                if (updated == 0) {
                    status.setRollbackOnly();
                    return false;
                }
                occupancySlotMapper.updateHoldExpiresAtByBookingId(booking.getBookingId(), deadlineUtc, nowUtc);
                return true;
            });
            if (!Boolean.TRUE.equals(synced)) {
                handleConcurrentStateChange(task, nowUtc);
                return;
            }
        }

        // 订单仍为 PENDING_PAYMENT 时不得标为 DONE：未到截止时间延后至截止点等待，已过截止时间按退避继续跟踪。
        if (nowUtc.isBefore(deadlineUtc)) {
            int updated = compensationTaskMapper.markRetry(
                    task.getTaskId(),
                    safeAttemptCount(task),
                    deadlineUtc,
                    "WAITING_ORDER_PAYMENT_OR_CLOSE",
                    nowUtc,
                    task.getNextAttemptAt()
            );
            if (updated != 1) {
                log.warn("预约补偿任务租约已变更，放弃延后至支付截止点，taskId={}，bookingId={}",
                        task.getTaskId(), task.getBookingId());
            }
            return;
        }
        scheduleRetryOrDead(task, "ORDER_STILL_PENDING_PAYMENT", nowUtc);
    }

    private void convergePaidOrder(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            Long orderId,
            LocalDateTime nowUtc
    ) {
        ConfirmOutcome outcome = transactionTemplate.execute(status -> {
            int updated = bookingMapper.markConfirmedByVersion(
                    booking.getBookingId(),
                    orderId,
                    booking.getBookingStatus(),
                    booking.getVersion(),
                    nowUtc
            );
            if (updated == 0) {
                status.setRollbackOnly();
                return ConfirmOutcome.CONCURRENT_STATE_CHANGED;
            }
            occupancySlotMapper.confirmHeldSlotsByBookingId(booking.getBookingId(), nowUtc);
            int confirmedCount = occupancySlotMapper.countConfirmedByBookingId(booking.getBookingId());
            if (confirmedCount != booking.getSlotCount()) {
                status.setRollbackOnly();
                return ConfirmOutcome.SLOT_COUNT_MISMATCH;
            }
            bookingIdempotencyMapper.updateCompensatingByBookingId(
                    booking.getBookingId(),
                    BookingIdempotencyStatus.SUCCEEDED,
                    "SUCCESS",
                    nowUtc
            );
            compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
            return ConfirmOutcome.CONFIRMED;
        });

        if (outcome == ConfirmOutcome.CONCURRENT_STATE_CHANGED) {
            handleConcurrentStateChange(task, nowUtc);
            return;
        }
        if (outcome == ConfirmOutcome.SLOT_COUNT_MISMATCH) {
            log.error("订单已支付但占片确认数不一致，已回滚本次确认并转入 CONFIRMING，bookingId={}，expectedSlots={}",
                    booking.getBookingId(), booking.getSlotCount());
            handoffToConfirming(task, booking, orderId, nowUtc);
        }
    }

    private void handoffToConfirming(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            Long orderId,
            LocalDateTime nowUtc
    ) {
        Boolean handedOff = transactionTemplate.execute(status -> {
            int updated = bookingMapper.markConfirmingByVersion(
                    booking.getBookingId(),
                    orderId,
                    booking.getVersion(),
                    nowUtc
            );
            if (updated == 0) {
                status.setRollbackOnly();
                return false;
            }
            enqueueTaskIgnore(
                    booking.getBookingId(),
                    orderId,
                    CompensationTaskType.RECONCILE_CONFIRMING,
                    CompensationTaskType.sourceEventId(CompensationTaskType.RECONCILE_CONFIRMING, booking.getBookingId()),
                    nowUtc.plusSeconds(CONFIRM_HANDOFF_DELAY_SECONDS),
                    "OCCUPANCY_COUNT_MISMATCH",
                    nowUtc
            );
            compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
            return true;
        });
        if (!Boolean.TRUE.equals(handedOff)) {
            handleConcurrentStateChange(task, nowUtc);
        }
    }

    private void releaseClosedBooking(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            Long orderId,
            String targetStatus,
            LocalDateTime nowUtc
    ) {
        Boolean released = transactionTemplate.execute(status -> {
            int updated = bookingMapper.markClosedByVersion(
                    booking.getBookingId(),
                    orderId,
                    targetStatus,
                    booking.getBookingStatus(),
                    booking.getVersion(),
                    nowUtc
            );
            if (updated == 0) {
                status.setRollbackOnly();
                return false;
            }
            List<LocalDateTime> releasedSlots =
                    occupancySlotMapper.findSlotStartsByBookingId(booking.getBookingId());
            occupancySlotMapper.deleteHeldOrReleasingByBookingId(booking.getBookingId());
            occupiedSlotCacheSupport.evictAfterCommit(booking.getCourtId(), releasedSlots);
            bookingIdempotencyMapper.updateCompensatingByBookingId(
                    booking.getBookingId(),
                    BookingIdempotencyStatus.SUCCEEDED,
                    targetStatus,
                    nowUtc
            );
            compensationTaskMapper.markDone(task.getTaskId(), orderId, nowUtc);
            return true;
        });
        if (!Boolean.TRUE.equals(released)) {
            handleConcurrentStateChange(task, nowUtc);
        }
    }

    private void convergeOrderNotFound(
            BookingCompensationTaskEntity task,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        boolean canExpirePendingOrderCreation = CompensationTaskType.RECONCILE_ORDER_PENDING.equals(task.getTaskType())
                && (BookingStatus.CREATING.equals(booking.getBookingStatus())
                || BookingStatus.ORDER_PENDING.equals(booking.getBookingStatus()));
        if (!canExpirePendingOrderCreation) {
            log.error("非建单中预约未查询到关联订单，拒绝盲目完成或释放，taskId={}，bookingId={}，bookingStatus={}，taskType={}",
                    task.getTaskId(), booking.getBookingId(), booking.getBookingStatus(), task.getTaskType());
            scheduleRetryOrDead(task, "ORDER_NOT_FOUND_FOR_BOOKING", nowUtc);
            return;
        }

        LocalDateTime graceEndUtc = booking.getCreatedAt()
                .plusSeconds(effectiveGraceSeconds(properties.getOrderCreateGraceSeconds()));
        if (nowUtc.isBefore(graceEndUtc)) {
            int updated = compensationTaskMapper.markRetry(
                    task.getTaskId(),
                    safeAttemptCount(task),
                    nowUtc.plusSeconds(GRACE_RETRY_DELAY_SECONDS),
                    "WAITING_ORDER_GRACE",
                    nowUtc,
                    task.getNextAttemptAt()
            );
            if (updated != 1) {
                log.warn("预约补偿任务租约已变更，放弃建单宽限期延后，taskId={}，bookingId={}",
                        task.getTaskId(), task.getBookingId());
            }
            return;
        }

        Boolean markedFailed = transactionTemplate.execute(status -> {
            int updated = bookingMapper.markCreateFailedByVersion(
                    booking.getBookingId(),
                    booking.getVersion(),
                    nowUtc
            );
            if (updated == 0) {
                status.setRollbackOnly();
                return false;
            }
            List<LocalDateTime> releasedSlots =
                    occupancySlotMapper.findSlotStartsByBookingId(booking.getBookingId());
            occupancySlotMapper.deleteHeldOrReleasingByBookingId(booking.getBookingId());
            occupiedSlotCacheSupport.evictAfterCommit(booking.getCourtId(), releasedSlots);
            bookingIdempotencyMapper.updateCompensatingByBookingId(
                    booking.getBookingId(),
                    BookingIdempotencyStatus.FAILED,
                    "ORDER_NOT_CREATED",
                    nowUtc
            );
            compensationTaskMapper.markDone(task.getTaskId(), null, nowUtc);
            return true;
        });
        if (!Boolean.TRUE.equals(markedFailed)) {
            handleConcurrentStateChange(task, nowUtc);
        }
    }

    private void handleConcurrentStateChange(BookingCompensationTaskEntity task, LocalDateTime nowUtc) {
        BookingEntity latest = bookingMapper.selectById(task.getBookingId());
        if (latest == null
                || TERMINAL_BOOKING_STATUSES.contains(latest.getBookingStatus())
                || isTaskObsoleteForStatus(task.getTaskType(), latest.getBookingStatus())) {
            compensationTaskMapper.markDone(task.getTaskId(), latest == null ? null : latest.getOrderId(), nowUtc);
            return;
        }
        scheduleRetryOrDead(task, "BOOKING_VERSION_CONFLICT", nowUtc);
    }

    private boolean isTaskObsoleteForStatus(String taskType, String bookingStatus) {
        if (CompensationTaskType.RECONCILE_ORDER_PENDING.equals(taskType)) {
            return BookingStatus.PENDING_PAYMENT.equals(bookingStatus)
                    || BookingStatus.CONFIRMING.equals(bookingStatus)
                    || BookingStatus.CANCEL_PENDING.equals(bookingStatus)
                    || BookingStatus.RELEASING.equals(bookingStatus);
        }
        if (CompensationTaskType.RECONCILE_PENDING_PAYMENT.equals(taskType)) {
            return BookingStatus.CONFIRMING.equals(bookingStatus)
                    || BookingStatus.CANCEL_PENDING.equals(bookingStatus)
                    || BookingStatus.RELEASING.equals(bookingStatus);
        }
        if (CompensationTaskType.RECONCILE_CONFIRMING.equals(taskType)) {
            return BookingStatus.CANCEL_PENDING.equals(bookingStatus)
                    || BookingStatus.RELEASING.equals(bookingStatus);
        }
        if (CompensationTaskType.RECONCILE_CANCEL_PENDING.equals(taskType)) {
            return !BookingStatus.CANCEL_PENDING.equals(bookingStatus);
        }
        return false;
    }

    private String resolveClosedTargetStatus(String closeReason) {
        if (CLOSE_REASON_USER_CANCEL.equals(closeReason)) {
            return BookingStatus.CANCELLED;
        }
        if (CLOSE_REASON_TIMEOUT.equals(closeReason)) {
            return BookingStatus.EXPIRED;
        }
        return null;
    }

    private Long parseOrderId(String orderIdText) {
        if (orderIdText == null || orderIdText.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(orderIdText);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void scheduleRetryOrDead(
            BookingCompensationTaskEntity task,
            String errorCode,
            LocalDateTime nowUtc
    ) {
        int nextAttempt = safeAttemptCount(task) + 1;
        String truncatedError = truncateErrorCode(errorCode);
        if (nextAttempt >= Math.max(1, properties.getMaxAttempts())) {
            int updated = compensationTaskMapper.markDead(
                    task.getTaskId(), nextAttempt, truncatedError, nowUtc, task.getNextAttemptAt()
            );
            if (updated == 1) {
                log.error("预约补偿任务达到最大重试次数转入 DEAD，taskId={}，bookingId={}，errorCode={}",
                        task.getTaskId(), task.getBookingId(), truncatedError);
            } else {
                log.warn("预约补偿任务租约已变更，放弃标记 DEAD，taskId={}，bookingId={}，errorCode={}",
                        task.getTaskId(), task.getBookingId(), truncatedError);
            }
            return;
        }
        long delaySeconds = Math.min(300L, 5L * (1L << Math.min(6, nextAttempt - 1)));
        int updated = compensationTaskMapper.markRetry(
                task.getTaskId(),
                nextAttempt,
                nowUtc.plusSeconds(delaySeconds),
                truncatedError,
                nowUtc,
                task.getNextAttemptAt()
        );
        if (updated != 1) {
            log.warn("预约补偿任务租约已变更，放弃写回 RETRYING，taskId={}，bookingId={}，errorCode={}",
                    task.getTaskId(), task.getBookingId(), truncatedError);
        }
    }

    private int safeAttemptCount(BookingCompensationTaskEntity task) {
        return task.getAttemptCount() == null ? 0 : task.getAttemptCount();
    }

    private void enqueueTaskIgnore(
            Long bookingId,
            Long orderId,
            String taskType,
            String sourceEventId,
            LocalDateTime nextAttemptAt,
            String lastErrorCode,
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
        task.setNextAttemptAt(nextAttemptAt);
        task.setLastErrorCode(truncateErrorCode(lastErrorCode));
        task.setCreatedAt(nowUtc);
        task.setUpdatedAt(nowUtc);
        compensationTaskMapper.insertIgnore(task);
    }

    private long effectiveGraceSeconds(long configuredGraceSeconds) {
        long timeoutSeconds = orderServiceClientProperties.getTimeout() == null
                ? 5L
                : Math.max(1L, orderServiceClientProperties.getTimeout().toSeconds());
        long minSafeGraceSeconds = Math.max(MIN_GRACE_SECONDS, timeoutSeconds * 3L);
        return Math.max(minSafeGraceSeconds, configuredGraceSeconds);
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

    private enum ConfirmOutcome {
        CONFIRMED,
        SLOT_COUNT_MISMATCH,
        CONCURRENT_STATE_CHANGED
    }
}
