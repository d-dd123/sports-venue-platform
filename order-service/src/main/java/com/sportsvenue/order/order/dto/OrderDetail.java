package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.constant.OrderRefundStatus;
import com.sportsvenue.order.order.entity.OrderEntity;
import com.sportsvenue.order.order.entity.OrderPriceSnapshotEntity;
import com.sportsvenue.order.payment.dto.PaymentRecordItem;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;
import com.sportsvenue.order.refund.dto.RefundRecordItem;
import com.sportsvenue.order.refund.entity.RefundRecordEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 订单详情视图，对应 OpenAPI 的 OrderDetail。
 */
public record OrderDetail(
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
        Instant updatedAt,
        List<OrderPriceSnapshotItem> priceSnapshots,
        List<PaymentRecordItem> payments,
        List<RefundRecordItem> refunds
) {

    public static OrderDetail from(
            OrderEntity entity,
            List<OrderPriceSnapshotEntity> snapshots,
            List<PaymentRecordEntity> paymentRecords,
            List<RefundRecordEntity> refundRecords
    ) {
        return from(entity, null, snapshots, paymentRecords, refundRecords);
    }

    public static OrderDetail from(
            OrderEntity entity,
            String userNickname,
            List<OrderPriceSnapshotEntity> snapshots,
            List<PaymentRecordEntity> paymentRecords,
            List<RefundRecordEntity> refundRecords
    ) {
        List<OrderPriceSnapshotItem> snapshotItems = snapshots == null
                ? List.of()
                : snapshots.stream().map(OrderPriceSnapshotItem::from).toList();
        List<PaymentRecordItem> paymentItems = paymentRecords == null
                ? List.of()
                : paymentRecords.stream().map(PaymentRecordItem::from).toList();
        List<RefundRecordItem> refundItems = refundRecords == null
                ? List.of()
                : refundRecords.stream().map(RefundRecordItem::from).toList();
        return new OrderDetail(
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
                entity.getUpdatedAt().toInstant(ZoneOffset.UTC),
                snapshotItems,
                paymentItems,
                refundItems
        );
    }
}
