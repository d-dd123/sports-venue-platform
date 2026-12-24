package com.sportsvenue.order.outbox.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.order.outbox.constant.OutboxEventType;
import com.sportsvenue.order.outbox.constant.OutboxPublishStatus;
import com.sportsvenue.order.outbox.entity.MessageOutboxEntity;
import com.sportsvenue.order.outbox.mapper.MessageOutboxMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 订单本地事务可靠事件发件箱写入服务（与 orders 状态更新在同一本地事务内落库）。
 */
@Service
public class OrderOutboxService {

    private final MessageOutboxMapper messageOutboxMapper;
    private final OrderOutboxRelayService orderOutboxRelayService;
    private final ObjectMapper objectMapper;

    public OrderOutboxService(
            MessageOutboxMapper messageOutboxMapper,
            OrderOutboxRelayService orderOutboxRelayService,
            ObjectMapper objectMapper
    ) {
        this.messageOutboxMapper = messageOutboxMapper;
        this.orderOutboxRelayService = orderOutboxRelayService;
        this.objectMapper = objectMapper;
    }

    /**
     * 写入 OrderPaid 事件至 message_outbox。
     */
    public void saveOrderPaidEvent(
            Long orderId,
            String orderNo,
            Long bookingId,
            Long userId,
            Long paymentId,
            BigDecimal totalAmount,
            long aggregateVersion,
            LocalDateTime paidAtUtc
    ) {
        String eventId = OutboxEventType.orderPaidEventId(orderId);
        Instant occurredAt = paidAtUtc.toInstant(ZoneOffset.UTC);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("eventType", OutboxEventType.ORDER_PAID);
        payload.put("orderId", orderId.toString());
        payload.put("orderNo", orderNo);
        payload.put("bookingId", bookingId.toString());
        payload.put("userId", userId.toString());
        payload.put("paymentId", paymentId.toString());
        payload.put("totalAmount", totalAmount);
        payload.put("paidAt", occurredAt);
        payload.put("occurredAt", occurredAt);

        insertOutboxRecord(eventId, orderId, OutboxEventType.ORDER_PAID, aggregateVersion, payload, paidAtUtc);
    }

    /**
     * 写入 OrderClosed 事件至 message_outbox。
     */
    public void saveOrderClosedEvent(
            Long orderId,
            String orderNo,
            Long bookingId,
            Long userId,
            String closeReason,
            long aggregateVersion,
            LocalDateTime closedAtUtc
    ) {
        String eventId = OutboxEventType.orderClosedEventId(orderId);
        Instant occurredAt = closedAtUtc.toInstant(ZoneOffset.UTC);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("eventType", OutboxEventType.ORDER_CLOSED);
        payload.put("orderId", orderId.toString());
        payload.put("orderNo", orderNo);
        payload.put("bookingId", bookingId.toString());
        payload.put("userId", userId.toString());
        payload.put("closeReason", closeReason);
        payload.put("closedAt", occurredAt);
        payload.put("occurredAt", occurredAt);

        insertOutboxRecord(eventId, orderId, OutboxEventType.ORDER_CLOSED, aggregateVersion, payload, closedAtUtc);
    }

    /**
     * 写入 ORDER_REFUNDED 事件至 message_outbox。
     */
    public void saveOrderRefundedEvent(
            Long orderId,
            String orderNo,
            Long bookingId,
            Long userId,
            Long refundId,
            String refundNo,
            BigDecimal refundAmount,
            String refundChannel,
            long aggregateVersion,
            LocalDateTime refundedAtUtc
    ) {
        String eventId = OutboxEventType.orderRefundedEventId(orderId);
        Instant occurredAt = refundedAtUtc.toInstant(ZoneOffset.UTC);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("eventType", OutboxEventType.ORDER_REFUNDED);
        payload.put("orderId", orderId.toString());
        payload.put("orderNo", orderNo);
        payload.put("bookingId", bookingId.toString());
        payload.put("userId", userId.toString());
        payload.put("refundId", refundId.toString());
        payload.put("refundNo", refundNo);
        payload.put("refundAmount", refundAmount);
        payload.put("refundChannel", refundChannel);
        payload.put("refundedAt", occurredAt);
        payload.put("occurredAt", occurredAt);

        insertOutboxRecord(eventId, orderId, OutboxEventType.ORDER_REFUNDED, aggregateVersion, payload, refundedAtUtc);
    }

    private void insertOutboxRecord(
            String eventId,
            Long orderId,
            String eventType,
            long aggregateVersion,
            Map<String, Object> payload,
            LocalDateTime nowUtc
    ) {
        MessageOutboxEntity entity = new MessageOutboxEntity();
        entity.setEventId(eventId);
        entity.setAggregateType(OutboxEventType.AGGREGATE_TYPE_ORDER);
        entity.setAggregateId(orderId.toString());
        entity.setEventType(eventType);
        entity.setAggregateVersion(aggregateVersion);
        entity.setPayload(serializePayload(payload));
        entity.setOccurredAt(nowUtc);
        entity.setDeliverAfter(nowUtc);
        entity.setPublishStatus(OutboxPublishStatus.PENDING);
        entity.setAttemptCount(0);
        entity.setNextAttemptAt(nowUtc);
        entity.setLastError(null);
        entity.setCreatedAt(nowUtc);
        messageOutboxMapper.insert(entity);
        triggerRelayAfterCommit(eventId);
    }

    private void triggerRelayAfterCommit(String eventId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    orderOutboxRelayService.requestAsyncPublish(eventId);
                }
            });
            return;
        }
        orderOutboxRelayService.requestAsyncPublish(eventId);
    }

    private String serializePayload(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("序列化订单 Outbox 事件负载失败", ex);
        }
    }
}
