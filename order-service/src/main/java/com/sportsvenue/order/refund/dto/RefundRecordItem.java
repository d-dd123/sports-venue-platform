package com.sportsvenue.order.refund.dto;

import com.sportsvenue.order.refund.entity.RefundRecordEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 订单退款记录明细，对应 OpenAPI 的 RefundRecordItem。
 */
public record RefundRecordItem(
        String refundId,
        String refundNo,
        String paymentId,
        String refundRequestKey,
        String refundChannel,
        BigDecimal amount,
        String refundStatus,
        String reason,
        Instant requestedAt,
        Instant completedAt,
        String failureCode
) {

    public static RefundRecordItem from(RefundRecordEntity entity) {
        return new RefundRecordItem(
                entity.getRefundId().toString(),
                entity.getRefundNo(),
                entity.getPaymentId().toString(),
                entity.getRefundRequestKey(),
                entity.getRefundChannel(),
                entity.getAmount(),
                entity.getRefundStatus(),
                entity.getReason(),
                entity.getRequestedAt().toInstant(ZoneOffset.UTC),
                entity.getCompletedAt() == null ? null : entity.getCompletedAt().toInstant(ZoneOffset.UTC),
                entity.getFailureCode()
        );
    }
}
