package com.sportsvenue.order.payment.dto;

import com.sportsvenue.order.payment.entity.PaymentRecordEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 支付尝试记录视图，对应 OpenAPI 的 PaymentRecordItem。
 */
public record PaymentRecordItem(
        String paymentId,
        String paymentRequestKey,
        BigDecimal amount,
        String paymentStatus,
        Instant requestedAt,
        Instant completedAt,
        String failureCode
) {

    public static PaymentRecordItem from(PaymentRecordEntity entity) {
        return new PaymentRecordItem(
                entity.getPaymentId().toString(),
                entity.getPaymentRequestKey(),
                entity.getAmount(),
                entity.getPaymentStatus(),
                entity.getRequestedAt() == null ? null : entity.getRequestedAt().toInstant(ZoneOffset.UTC),
                entity.getCompletedAt() == null ? null : entity.getCompletedAt().toInstant(ZoneOffset.UTC),
                entity.getFailureCode()
        );
    }
}
