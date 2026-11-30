package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.entity.OrderEntity;
import com.sportsvenue.order.order.entity.OrderPriceSnapshotEntity;
import com.sportsvenue.order.payment.dto.PaymentRecordItem;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;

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
        String closeReason,
        Instant paidAt,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt,
        List<OrderPriceSnapshotItem> priceSnapshots,
        List<PaymentRecordItem> payments
) {

    public static OrderDetail from(
            OrderEntity entity,
            List<OrderPriceSnapshotEntity> snapshots,
            List<PaymentRecordEntity> paymentRecords
    ) {
        List<OrderPriceSnapshotItem> snapshotItems = snapshots == null
                ? List.of()
                : snapshots.stream().map(OrderPriceSnapshotItem::from).toList();
        List<PaymentRecordItem> paymentItems = paymentRecords == null
                ? List.of()
                : paymentRecords.stream().map(PaymentRecordItem::from).toList();
        return new OrderDetail(
                entity.getOrderId().toString(),
                entity.getOrderNo(),
                entity.getBookingId().toString(),
                entity.getUserId().toString(),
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
                entity.getCloseReason(),
                entity.getPaidAt() == null ? null : entity.getPaidAt().toInstant(ZoneOffset.UTC),
                entity.getClosedAt() == null ? null : entity.getClosedAt().toInstant(ZoneOffset.UTC),
                entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt().toInstant(ZoneOffset.UTC),
                snapshotItems,
                paymentItems
        );
    }
}
