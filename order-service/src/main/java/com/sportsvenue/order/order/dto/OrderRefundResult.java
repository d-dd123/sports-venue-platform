package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.entity.OrderEntity;
import com.sportsvenue.order.refund.dto.RefundRecordItem;
import com.sportsvenue.order.refund.entity.RefundRecordEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 内部退款成功响应，对应 OpenAPI 的 OrderRefundResult。
 */
public record OrderRefundResult(
        String orderId,
        String orderNo,
        String bookingId,
        String orderStatus,
        String refundStatus,
        BigDecimal refundedAmount,
        Instant refundedAt,
        RefundRecordItem refund
) {

    public static OrderRefundResult from(OrderEntity order, RefundRecordEntity refund) {
        return new OrderRefundResult(
                order.getOrderId().toString(),
                order.getOrderNo(),
                order.getBookingId().toString(),
                order.getOrderStatus(),
                order.getRefundStatus(),
                order.getRefundedAmount(),
                order.getRefundedAt() == null ? null : order.getRefundedAt().toInstant(ZoneOffset.UTC),
                RefundRecordItem.from(refund)
        );
    }
}
