package com.sportsvenue.order.order.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 订单幂等请求摘要计算工具：将规范化请求序列化为 32 字节 SHA-256，防止同键异参重放。
 */
public final class OrderRequestHashSupport {

    private OrderRequestHashSupport() {
    }

    public static byte[] hashCreateOrderRequest(
            Long bookingId,
            Long userId,
            Long venueId,
            Long courtId,
            Long merchantIdSnapshot,
            String venueNameSnapshot,
            String courtCodeSnapshot,
            String sportTypeSnapshot,
            LocalDate businessDate,
            String venueZoneId,
            BigDecimal totalAmount,
            List<CanonicalSlot> sortedSlots
    ) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("CREATE|")
                .append(bookingId).append('|')
                .append(userId).append('|')
                .append(venueId).append('|')
                .append(courtId).append('|')
                .append(merchantIdSnapshot).append('|')
                .append(venueNameSnapshot).append('|')
                .append(courtCodeSnapshot).append('|')
                .append(sportTypeSnapshot).append('|')
                .append(businessDate).append('|')
                .append(venueZoneId).append('|')
                .append(totalAmount.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        for (CanonicalSlot slot : sortedSlots) {
            sb.append('|')
                    .append(slot.bookingSlotId()).append(':')
                    .append(slot.courtId()).append(':')
                    .append(slot.slotStartAtUtc().toString()).append(':')
                    .append(slot.unitAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        }
        return sha256(sb.toString());
    }

    public static byte[] hashPayOrderRequest(Long orderId, Long userId, BigDecimal amount) {
        String raw = "PAY|"
                + orderId + '|'
                + userId + '|'
                + amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        return sha256(raw);
    }

    public static byte[] hashCancelOrderRequest(Long orderId, Long userId) {
        String raw = "CANCEL|"
                + orderId + '|'
                + userId;
        return sha256(raw);
    }

    public static byte[] hashRefundOrderRequest(Long orderId, Long bookingId, Long userId) {
        String raw = "REFUND|"
                + orderId + '|'
                + bookingId + '|'
                + userId;
        return sha256(raw);
    }

    public static byte[] sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(raw.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public record CanonicalSlot(
            Long bookingSlotId,
            Long courtId,
            Instant slotStartAtUtc,
            BigDecimal unitAmount
    ) {
    }
}
