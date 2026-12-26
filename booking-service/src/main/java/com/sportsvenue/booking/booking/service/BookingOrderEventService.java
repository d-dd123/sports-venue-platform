package com.sportsvenue.booking.booking.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.sportsvenue.booking.config.BookingRocketMqProperties;
import com.sportsvenue.booking.inbox.service.MessageInboxService;
import com.sportsvenue.booking.occupancy.mapper.OccupancySlotMapper;
import com.sportsvenue.booking.occupancy.support.OccupiedSlotCacheSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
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
 * 预约订单领域事件消费处理器：
 * 基于 message_inbox 幂等去重与 booking FOR UPDATE 串行化，
 * 将 OrderPaid 推进为 CONFIRMED（并确认 occupancy_slot），将 OrderClosed 推进为 CANCELLED/EXPIRED（并删行释放 occupancy_slot）。
 */
@Service
public class BookingOrderEventService {

    private static final Logger log = LoggerFactory.getLogger(BookingOrderEventService.class);
    private static final String EVENT_ORDER_PAID = "OrderPaid";
    private static final String EVENT_ORDER_CLOSED = "OrderClosed";
    private static final String EVENT_ORDER_REFUNDED = "ORDER_REFUNDED";
    private static final String ORDER_STATUS_REFUNDED = "REFUNDED";
    private static final String CLOSE_REASON_USER_CANCEL = "USER_CANCEL";
    private static final String CLOSE_REASON_TIMEOUT = "TIMEOUT";
    private static final long CONFIRM_HANDOFF_DELAY_SECONDS = 5L;

    private static final Set<String> CONFIRMABLE_BOOKING_STATUSES = Set.of(
            BookingStatus.CREATING,
            BookingStatus.ORDER_PENDING,
            BookingStatus.PENDING_PAYMENT,
            BookingStatus.CONFIRMING
    );
    private static final Set<String> RELEASABLE_BOOKING_STATUSES = Set.of(
            BookingStatus.CREATING,
            BookingStatus.ORDER_PENDING,
            BookingStatus.PENDING_PAYMENT,
            BookingStatus.RELEASING
    );
    private static final Set<String> REFUND_CANCELLABLE_BOOKING_STATUSES = Set.of(
            BookingStatus.CANCEL_PENDING,
            BookingStatus.CONFIRMED
    );
    private static final Set<String> CLOSED_BOOKING_STATUSES = Set.of(
            BookingStatus.CANCELLED,
            BookingStatus.EXPIRED,
            BookingStatus.CREATE_FAILED
    );

    private final ObjectMapper objectMapper;
    private final MessageInboxService messageInboxService;
    private final BookingMapper bookingMapper;
    private final OccupancySlotMapper occupancySlotMapper;
    private final OccupiedSlotCacheSupport occupiedSlotCacheSupport;
    private final BookingIdempotencyMapper bookingIdempotencyMapper;
    private final BookingCompensationTaskMapper compensationTaskMapper;
    private final OrderServiceClient orderServiceClient;
    private final BookingRocketMqProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public BookingOrderEventService(
            ObjectMapper objectMapper,
            MessageInboxService messageInboxService,
            BookingMapper bookingMapper,
            OccupancySlotMapper occupancySlotMapper,
            OccupiedSlotCacheSupport occupiedSlotCacheSupport,
            BookingIdempotencyMapper bookingIdempotencyMapper,
            BookingCompensationTaskMapper compensationTaskMapper,
            OrderServiceClient orderServiceClient,
            BookingRocketMqProperties properties,
            PlatformTransactionManager transactionManager,
            Clock applicationClock
    ) {
        this.objectMapper = objectMapper;
        this.messageInboxService = messageInboxService;
        this.bookingMapper = bookingMapper;
        this.occupancySlotMapper = occupancySlotMapper;
        this.occupiedSlotCacheSupport = occupiedSlotCacheSupport;
        this.bookingIdempotencyMapper = bookingIdempotencyMapper;
        this.compensationTaskMapper = compensationTaskMapper;
        this.orderServiceClient = orderServiceClient;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = applicationClock;
    }

    /**
     * 处理来自 RocketMQ 的单条订单事件。
     *
     * @return true 表示消费成功（含幂等跳过及不可恢复毒丸消息）；false 表示需要稍后重试（RECONSUME_LATER）
     */
    public boolean handleOrderEvent(String messageTag, String messageKey, String bodyJson) {
        ParsedOrderEvent parsed = parseEvent(messageTag, messageKey, bodyJson);
        if (parsed == null) {
            return true;
        }

        String consumerName = properties.getConsumerGroup();
        LocalDateTime nowUtc = currentUtcTime();
        EventOutcome outcome;
        try {
            outcome = transactionTemplate.execute(status -> {
                boolean alreadyDone = messageInboxService.claimInCurrentTransaction(
                        consumerName, parsed.eventId(), parsed.eventType(), nowUtc
                );
                if (alreadyDone) {
                    return EventOutcome.DONE;
                }

                BookingEntity booking = bookingMapper.findByIdForUpdate(parsed.bookingId());
                if (booking == null) {
                    log.warn("订单事件对应预约不存在，标记 inbox DONE 跳过：eventId={}，bookingId={}",
                            parsed.eventId(), parsed.bookingId());
                    messageInboxService.markDone(consumerName, parsed.eventId(), nowUtc);
                    return EventOutcome.DONE;
                }

                if (EVENT_ORDER_PAID.equals(parsed.eventType())) {
                    return handleOrderPaidInTx(status, consumerName, parsed, booking, nowUtc);
                }
                if (EVENT_ORDER_REFUNDED.equals(parsed.eventType())) {
                    return handleOrderRefundedInTx(status, consumerName, parsed, booking, nowUtc);
                }
                return handleOrderClosedInTx(status, consumerName, parsed, booking, nowUtc);
            });
        } catch (DuplicateKeyException ex) {
            log.warn("订单事件消费遭遇并发插入冲突，稍后重试：eventId={}，error={}",
                    parsed.eventId(), ex.getMostSpecificCause().getMessage());
            return false;
        } catch (DataAccessException ex) {
            log.warn("订单事件消费数据库异常，将触发重试：eventId={}，bookingId={}",
                    parsed.eventId(), parsed.bookingId(), ex);
            safeRecordRetry(consumerName, parsed, nowUtc, ex.getClass().getSimpleName());
            return false;
        }

        if (outcome == null) {
            return false;
        }
        if (outcome.status() == OutcomeType.DONE) {
            return true;
        }
        if (outcome.status() == OutcomeType.SLOT_COUNT_MISMATCH) {
            handoffToConfirming(parsed.bookingId(), parsed.orderId(), nowUtc);
            safeRecordRetry(consumerName, parsed, nowUtc, outcome.errorCode());
            return false;
        }
        if (outcome.status() == OutcomeType.VERIFY_REFUNDED_CANCELLED) {
            return verifyLateOrderPaidOnCancelledBooking(consumerName, parsed, nowUtc);
        }
        safeRecordRetry(consumerName, parsed, nowUtc, outcome.errorCode());
        return false;
    }

    private EventOutcome handleOrderPaidInTx(
            org.springframework.transaction.TransactionStatus status,
            String consumerName,
            ParsedOrderEvent event,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (BookingStatus.CONFIRMED.equals(booking.getBookingStatus())
                || BookingStatus.CANCEL_PENDING.equals(booking.getBookingStatus())) {
            messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
            return EventOutcome.DONE;
        }
        if (BookingStatus.CANCELLED.equals(booking.getBookingStatus())) {
            String refundedEventId = "ORDER_REFUNDED:" + event.orderId();
            if (event.orderId().equals(booking.getOrderId())
                    && messageInboxService.isDone(consumerName, refundedEventId)) {
                log.info("收到迟到 OrderPaid 事件，预约已消费对应 ORDER_REFUNDED 进入 CANCELLED 终态，幂等标记 DONE 跳过：eventId={}，bookingId={}，orderId={}",
                        event.eventId(), booking.getBookingId(), event.orderId());
                messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
                return EventOutcome.DONE;
            }
            status.setRollbackOnly();
            return EventOutcome.verifyRefundedCancelled();
        }
        if (CLOSED_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            log.error("收到 OrderPaid 事件但预约已处于关闭终态，回滚等待人工/补偿核查：eventId={}，bookingId={}，status={}",
                    event.eventId(), booking.getBookingId(), booking.getBookingStatus());
            status.setRollbackOnly();
            return EventOutcome.retry("BOOKING_ALREADY_CLOSED_BEFORE_PAID");
        }
        if (!CONFIRMABLE_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            status.setRollbackOnly();
            return EventOutcome.retry("UNEXPECTED_BOOKING_STATUS_" + booking.getBookingStatus());
        }

        int updated = bookingMapper.markConfirmedByVersion(
                booking.getBookingId(),
                event.orderId(),
                booking.getBookingStatus(),
                booking.getVersion(),
                nowUtc
        );
        if (updated == 0) {
            status.setRollbackOnly();
            return EventOutcome.retry("CONCURRENT_STATE_CHANGED");
        }

        occupancySlotMapper.confirmHeldSlotsByBookingId(booking.getBookingId(), nowUtc);
        int confirmedCount = occupancySlotMapper.countConfirmedByBookingId(booking.getBookingId());
        if (confirmedCount != booking.getSlotCount()) {
            log.error("消费 OrderPaid 时占片确认数不一致，已回滚本次确认并转入 CONFIRMING：eventId={}，bookingId={}，confirmed={}，expected={}",
                    event.eventId(), booking.getBookingId(), confirmedCount, booking.getSlotCount());
            status.setRollbackOnly();
            return EventOutcome.slotCountMismatch();
        }

        bookingIdempotencyMapper.updateCompensatingByBookingId(
                booking.getBookingId(),
                BookingIdempotencyStatus.SUCCEEDED,
                "SUCCESS",
                nowUtc
        );
        messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
        log.info("消费 OrderPaid 成功并确认预约占片：eventId={}，bookingId={}，orderId={}",
                event.eventId(), booking.getBookingId(), event.orderId());
        return EventOutcome.DONE;
    }

    private EventOutcome handleOrderClosedInTx(
            org.springframework.transaction.TransactionStatus status,
            String consumerName,
            ParsedOrderEvent event,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (CLOSED_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            releaseHeldSlotsAndEvictCache(booking);
            bookingIdempotencyMapper.updateCompensatingByBookingId(
                    booking.getBookingId(),
                    BookingIdempotencyStatus.SUCCEEDED,
                    booking.getBookingStatus(),
                    nowUtc
            );
            messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
            return EventOutcome.DONE;
        }
        if (BookingStatus.CONFIRMED.equals(booking.getBookingStatus())
                || BookingStatus.CONFIRMING.equals(booking.getBookingStatus())) {
            log.error("收到 OrderClosed 事件但预约处于已确认/确认中状态，拒绝删除占片：eventId={}，bookingId={}，status={}",
                    event.eventId(), booking.getBookingId(), booking.getBookingStatus());
            status.setRollbackOnly();
            return EventOutcome.retry("BOOKING_CONFIRMED_CANNOT_CLOSE");
        }
        if (!RELEASABLE_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            status.setRollbackOnly();
            return EventOutcome.retry("UNEXPECTED_BOOKING_STATUS_" + booking.getBookingStatus());
        }

        int updated = bookingMapper.markClosedByVersion(
                booking.getBookingId(),
                event.orderId(),
                event.targetClosedBookingStatus(),
                booking.getBookingStatus(),
                booking.getVersion(),
                nowUtc
        );
        if (updated == 0) {
            status.setRollbackOnly();
            return EventOutcome.retry("CONCURRENT_STATE_CHANGED");
        }

        releaseHeldSlotsAndEvictCache(booking);
        bookingIdempotencyMapper.updateCompensatingByBookingId(
                booking.getBookingId(),
                BookingIdempotencyStatus.SUCCEEDED,
                event.targetClosedBookingStatus(),
                nowUtc
        );
        messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
        log.info("消费 OrderClosed 成功并释放预约占片：eventId={}，bookingId={}，orderId={}，targetStatus={}",
                event.eventId(), booking.getBookingId(), event.orderId(), event.targetClosedBookingStatus());
        return EventOutcome.DONE;
    }

    private EventOutcome handleOrderRefundedInTx(
            org.springframework.transaction.TransactionStatus status,
            String consumerName,
            ParsedOrderEvent event,
            BookingEntity booking,
            LocalDateTime nowUtc
    ) {
        if (BookingStatus.CANCELLED.equals(booking.getBookingStatus())) {
            releaseRefundedSlotsAndEvictCache(booking);
            bookingIdempotencyMapper.updateCompensatingByBookingId(
                    booking.getBookingId(),
                    BookingIdempotencyStatus.SUCCEEDED,
                    BookingStatus.CANCELLED,
                    nowUtc
            );
            messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
            return EventOutcome.DONE;
        }
        if (!REFUND_CANCELLABLE_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
            log.warn("收到 ORDER_REFUNDED 事件但预约当前状态不可直接转 CANCELLED，等待对账或重试：eventId={}，bookingId={}，status={}",
                    event.eventId(), booking.getBookingId(), booking.getBookingStatus());
            status.setRollbackOnly();
            return EventOutcome.retry("UNEXPECTED_BOOKING_STATUS_" + booking.getBookingStatus());
        }

        int updated = bookingMapper.markCancelledByRefundVersion(
                booking.getBookingId(),
                event.orderId(),
                booking.getBookingStatus(),
                booking.getVersion(),
                nowUtc
        );
        if (updated == 0) {
            status.setRollbackOnly();
            return EventOutcome.retry("CONCURRENT_STATE_CHANGED");
        }

        releaseRefundedSlotsAndEvictCache(booking);
        bookingIdempotencyMapper.updateCompensatingByBookingId(
                booking.getBookingId(),
                BookingIdempotencyStatus.SUCCEEDED,
                BookingStatus.CANCELLED,
                nowUtc
        );
        messageInboxService.markDone(consumerName, event.eventId(), nowUtc);
        log.info("消费 ORDER_REFUNDED 成功并释放全部时间片：eventId={}，bookingId={}，orderId={}",
                event.eventId(), booking.getBookingId(), event.orderId());
        return EventOutcome.DONE;
    }

    private void releaseHeldSlotsAndEvictCache(BookingEntity booking) {
        List<LocalDateTime> releasedSlots = occupancySlotMapper.findSlotStartsByBookingId(booking.getBookingId());
        occupancySlotMapper.deleteHeldOrReleasingByBookingId(booking.getBookingId());
        occupiedSlotCacheSupport.evictAfterCommit(booking.getCourtId(), releasedSlots);
    }

    private void releaseRefundedSlotsAndEvictCache(BookingEntity booking) {
        List<LocalDateTime> releasedSlots = occupancySlotMapper.findSlotStartsByBookingId(booking.getBookingId());
        occupancySlotMapper.deleteAllByBookingIdAfterRefund(booking.getBookingId());
        occupiedSlotCacheSupport.evictAfterCommit(booking.getCourtId(), releasedSlots);
    }

    /**
     * 事务外核查已处于 CANCELLED 的预约是否对应已退款订单：
     * 若订单权威状态为 REFUNDED 且 orderId 匹配，说明该 OrderPaid 为补偿/退款后的合法迟到事件，直接标记 DONE 避免进 DLQ。
     */
    private boolean verifyLateOrderPaidOnCancelledBooking(
            String consumerName,
            ParsedOrderEvent parsed,
            LocalDateTime nowUtc
    ) {
        OrderLookupOutcome lookup = orderServiceClient.getOrderByBookingId(parsed.bookingId());
        switch (lookup) {
            case OrderLookupOutcome.Found found -> {
                OrderStatusPayload order = found.order();
                if (ORDER_STATUS_REFUNDED.equals(order.orderStatus())
                        && parsed.orderId().toString().equals(order.orderId())) {
                    try {
                        transactionTemplate.executeWithoutResult(status -> {
                            boolean alreadyDone = messageInboxService.claimInCurrentTransaction(
                                    consumerName, parsed.eventId(), parsed.eventType(), nowUtc
                            );
                            if (!alreadyDone) {
                                messageInboxService.markDone(consumerName, parsed.eventId(), nowUtc);
                            }
                        });
                        log.info("收到迟到 OrderPaid 事件且核实订单已为 REFUNDED 终态，幂等标记 DONE 跳过：eventId={}，bookingId={}，orderId={}",
                                parsed.eventId(), parsed.bookingId(), parsed.orderId());
                        return true;
                    } catch (DataAccessException ex) {
                        log.warn("标记迟到 OrderPaid 事件 DONE 失败，将稍后重试：eventId={}，bookingId={}",
                                parsed.eventId(), parsed.bookingId(), ex);
                        safeRecordRetry(consumerName, parsed, nowUtc, ex.getClass().getSimpleName());
                        return false;
                    }
                }
                log.error("收到 OrderPaid 事件但预约已 CANCELLED 且订单状态不符，回滚等待核查：eventId={}，bookingId={}，eventOrderId={}，actualOrderId={}，orderStatus={}",
                        parsed.eventId(), parsed.bookingId(), parsed.orderId(), order.orderId(), order.orderStatus());
                safeRecordRetry(consumerName, parsed, nowUtc, "BOOKING_ALREADY_CLOSED_BEFORE_PAID");
                return false;
            }
            case OrderLookupOutcome.NotFound ignored -> {
                log.error("收到 OrderPaid 事件但预约已 CANCELLED 且未查到关联订单，等待核查：eventId={}，bookingId={}",
                        parsed.eventId(), parsed.bookingId());
                safeRecordRetry(consumerName, parsed, nowUtc, "ORDER_NOT_FOUND_FOR_PAID_EVENT");
                return false;
            }
            case OrderLookupOutcome.Unavailable unavailable -> {
                log.warn("核查迟到 OrderPaid 对应订单状态失败，将稍后重试：eventId={}，bookingId={}，errorCode={}",
                        parsed.eventId(), parsed.bookingId(), unavailable.errorCode());
                safeRecordRetry(consumerName, parsed, nowUtc, unavailable.errorCode());
                return false;
            }
        }
    }

    private void handoffToConfirming(Long bookingId, Long orderId, LocalDateTime nowUtc) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                BookingEntity latest = bookingMapper.findByIdForUpdate(bookingId);
                if (latest == null || BookingStatus.CONFIRMED.equals(latest.getBookingStatus())) {
                    return;
                }
                if (BookingStatus.CREATING.equals(latest.getBookingStatus())
                        || BookingStatus.ORDER_PENDING.equals(latest.getBookingStatus())
                        || BookingStatus.PENDING_PAYMENT.equals(latest.getBookingStatus())) {
                    int updated = bookingMapper.markConfirmingByVersion(
                            bookingId,
                            orderId,
                            latest.getVersion(),
                            nowUtc
                    );
                    if (updated == 0) {
                        status.setRollbackOnly();
                        return;
                    }
                } else if (!BookingStatus.CONFIRMING.equals(latest.getBookingStatus())) {
                    return;
                }

                BookingCompensationTaskEntity task = new BookingCompensationTaskEntity();
                task.setTaskId(IdWorker.getId());
                task.setBookingId(bookingId);
                task.setOrderId(orderId);
                task.setTaskType(CompensationTaskType.RECONCILE_CONFIRMING);
                task.setSourceEventId(CompensationTaskType.sourceEventId(
                        CompensationTaskType.RECONCILE_CONFIRMING, bookingId
                ));
                task.setTaskStatus(CompensationTaskStatus.PENDING);
                task.setAttemptCount(0);
                task.setNextAttemptAt(nowUtc.plusSeconds(CONFIRM_HANDOFF_DELAY_SECONDS));
                task.setLastErrorCode("OCCUPANCY_COUNT_MISMATCH");
                task.setCreatedAt(nowUtc);
                task.setUpdatedAt(nowUtc);
                compensationTaskMapper.insertIgnore(task);
            });
        } catch (Exception ex) {
            log.warn("转入 CONFIRMING 补偿任务失败，bookingId={}", bookingId, ex);
        }
    }

    private void safeRecordRetry(
            String consumerName,
            ParsedOrderEvent event,
            LocalDateTime nowUtc,
            String errorSummary
    ) {
        try {
            messageInboxService.recordRetry(consumerName, event.eventId(), event.eventType(), nowUtc, errorSummary);
        } catch (Exception ex) {
            log.warn("写入 message_inbox RETRY 状态失败：eventId={}", event.eventId(), ex);
        }
    }

    private ParsedOrderEvent parseEvent(String messageTag, String messageKey, String bodyJson) {
        if (bodyJson == null || bodyJson.isBlank()) {
            log.error("收到空消息体，跳过消费：tag={}，key={}", messageTag, messageKey);
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(bodyJson);
            String eventId = readText(root, "eventId", messageKey);
            String eventType = readText(root, "eventType", messageTag);
            Long orderId = parsePositiveLong(readText(root, "orderId", null));
            Long bookingId = parsePositiveLong(readText(root, "bookingId", null));
            String closeReason = readText(root, "closeReason", null);

            if (eventId == null || eventType == null || orderId == null || bookingId == null) {
                log.error("订单事件缺少必要字段，跳过消费：tag={}，key={}，body={}", messageTag, messageKey, bodyJson);
                return null;
            }
            if (EVENT_ORDER_PAID.equals(eventType)) {
                return new ParsedOrderEvent(eventId, eventType, orderId, bookingId, null);
            }
            if (EVENT_ORDER_REFUNDED.equals(eventType)) {
                return new ParsedOrderEvent(eventId, eventType, orderId, bookingId, BookingStatus.CANCELLED);
            }
            if (EVENT_ORDER_CLOSED.equals(eventType)) {
                String targetStatus = resolveClosedTargetStatus(closeReason);
                if (targetStatus == null) {
                    log.error("OrderClosed 缺少有效 closeReason，跳过消费：eventId={}，closeReason={}", eventId, closeReason);
                    return null;
                }
                return new ParsedOrderEvent(eventId, eventType, orderId, bookingId, targetStatus);
            }
            log.warn("收到未订阅的订单事件类型，跳过消费：eventId={}，eventType={}", eventId, eventType);
            return null;
        } catch (Exception ex) {
            log.error("解析订单事件 JSON 失败，跳过消费：tag={}，key={}", messageTag, messageKey, ex);
            return null;
        }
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

    private String readText(JsonNode root, String fieldName, String fallback) {
        JsonNode node = root.get(fieldName);
        if (node != null && !node.isNull()) {
            String value = node.asText();
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return null;
    }

    private Long parsePositiveLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(raw.trim());
            return value > 0 ? value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private LocalDateTime currentUtcTime() {
        Instant nowInstant = Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
        return LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
    }

    private record ParsedOrderEvent(
            String eventId,
            String eventType,
            Long orderId,
            Long bookingId,
            String targetClosedBookingStatus
    ) {
    }

    private enum OutcomeType {
        DONE,
        RETRY,
        SLOT_COUNT_MISMATCH,
        VERIFY_REFUNDED_CANCELLED
    }

    private record EventOutcome(OutcomeType status, String errorCode) {

        private static final EventOutcome DONE = new EventOutcome(OutcomeType.DONE, null);
        private static final EventOutcome VERIFY_REFUNDED_CANCELLED =
                new EventOutcome(OutcomeType.VERIFY_REFUNDED_CANCELLED, "VERIFY_REFUNDED_CANCELLED");

        private static EventOutcome retry(String errorCode) {
            return new EventOutcome(OutcomeType.RETRY, errorCode);
        }

        private static EventOutcome slotCountMismatch() {
            return new EventOutcome(OutcomeType.SLOT_COUNT_MISMATCH, "OCCUPANCY_COUNT_MISMATCH");
        }

        private static EventOutcome verifyRefundedCancelled() {
            return VERIFY_REFUNDED_CANCELLED;
        }
    }
}
