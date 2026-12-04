package com.sportsvenue.booking.booking.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 支付后取消预约响应，对应 OpenAPI 的 BookingCancelResult。
 */
public record BookingCancelResult(
        String bookingId,
        String orderId,
        String bookingStatus,
        String refundStatus,
        String refundId,
        String refundNo,
        BigDecimal refundAmount,
        Instant refundedAt,
        Instant cancelDeadlineAt
) {
}
