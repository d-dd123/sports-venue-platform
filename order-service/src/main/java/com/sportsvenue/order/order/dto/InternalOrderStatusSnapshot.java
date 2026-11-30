package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.entity.OrderEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 服务间按预约反查订单权威状态响应，对应 OpenAPI 的 InternalOrderStatusSnapshot。
 */
public record InternalOrderStatusSnapshot(
        String orderId,
        String orderNo,
        String bookingId,
        String userId,
        String orderStatus,
        String closeReason,
        Instant paymentDeadline,
        BigDecimal totalAmount,
        Instant paidAt,
        Instant closedAt,
        Instant createdAt
) {

    public static InternalOrderStatusSnapshot from(OrderEntity entity) {
        return new InternalOrderStatusSnapshot(
                entity.getOrderId().toString(),
                entity.getOrderNo(),
                entity.getBookingId().toString(),
                entity.getUserId().toString(),
                entity.getOrderStatus(),
                entity.getCloseReason(),
                entity.getPaymentDeadline().toInstant(ZoneOffset.UTC),
                entity.getTotalAmount(),
                entity.getPaidAt() == null ? null : entity.getPaidAt().toInstant(ZoneOffset.UTC),
                entity.getClosedAt() == null ? null : entity.getClosedAt().toInstant(ZoneOffset.UTC),
                entity.getCreatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
