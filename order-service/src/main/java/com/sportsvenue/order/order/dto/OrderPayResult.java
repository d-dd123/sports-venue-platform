package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.entity.OrderEntity;
import com.sportsvenue.order.payment.dto.PaymentRecordItem;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 模拟支付成功响应，对应 OpenAPI 的 OrderPayResult。
 */
public record OrderPayResult(
        String orderId,
        String orderNo,
        String bookingId,
        String orderStatus,
        BigDecimal totalAmount,
        Instant paidAt,
        PaymentRecordItem payment
) {

    public static OrderPayResult from(OrderEntity order, PaymentRecordEntity payment) {
        return new OrderPayResult(
                order.getOrderId().toString(),
                order.getOrderNo(),
                order.getBookingId().toString(),
                order.getOrderStatus(),
                order.getTotalAmount(),
                order.getPaidAt() == null ? null : order.getPaidAt().toInstant(ZoneOffset.UTC),
                PaymentRecordItem.from(payment)
        );
    }
}
