package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.constant.OrderRefundStatus;
import com.sportsvenue.order.order.entity.OrderEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * 订单摘要视图，对应 OpenAPI 的 OrderSummary。
 */
public record OrderSummary(
        String orderId,
        String orderNo,
        String bookingId,
        String userId,
        String userNickname,
        String venueId,
        String courtId,
        String merchantIdSnapshot,
        String venueNameSnapshot,
        String courtCodeSnapshot,
        String sportTypeSnapshot,
        LocalDate businessDate,
        String venueZoneId,
        int slotCount,
        Instant paymentDeadline,
        BigDecimal totalAmount,
        String orderStatus,
        String refundStatus,
        BigDecimal refundedAmount,
        String closeReason,
        Instant paidAt,
        Instant refundedAt,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt
) {

    public static OrderSummary from(OrderEntity entity) {
        return from(entity, null);
    }

    public static OrderSummary from(OrderEntity entity, String userNickname) {
        return new OrderSummary(
                entity.getOrderId().toString(),
                entity.getOrderNo(),
                entity.getBookingId().toString(),
                entity.getUserId().toString(),
                userNickname,
                entity.getVenueId().toString(),
                entity.getCourtId().toString(),
                entity.getMerchantIdSnapshot().toString(),
                entity.getVenueNameSnapshot(),
                entity.getCourtCodeSnapshot(),
                entity.getSportTypeSnapshot(),
                entity.getBusinessDate(),
                entity.getVenueZoneId(),
                entity.getSlotCount(),
                entity.getPaymentDeadline().toInstant(ZoneOffset.UTC),
                entity.getTotalAmount(),
                entity.getOrderStatus(),
                entity.getRefundStatus() == null ? OrderRefundStatus.NONE : entity.getRefundStatus(),
                entity.getRefundedAmount() == null ? BigDecimal.ZERO.setScale(2) : entity.getRefundedAmount(),
                entity.getCloseReason(),
                entity.getPaidAt() == null ? null : entity.getPaidAt().toInstant(ZoneOffset.UTC),
                entity.getRefundedAt() == null ? null : entity.getRefundedAt().toInstant(ZoneOffset.UTC),
                entity.getClosedAt() == null ? null : entity.getClosedAt().toInstant(ZoneOffset.UTC),
                entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
