package com.sportsvenue.booking.booking.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 预约提交请求规范化 SHA-256 摘要计算工具。
 */
public final class BookingRequestHashSupport {

    private BookingRequestHashSupport() {
    }

    public static byte[] hashCreateBookingRequest(
            Long userId,
            Long venueId,
            Long courtId,
            LocalDate businessDate,
            BigDecimal expectedTotalAmount,
            List<Instant> sortedSlotStarts
    ) {
        StringBuilder sb = new StringBuilder(192);
        sb.append("BOOKING_CREATE|")
                .append(userId).append('|')
                .append(venueId).append('|')
                .append(courtId).append('|')
                .append(businessDate).append('|')
                .append(expectedTotalAmount.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        for (Instant slotStart : sortedSlotStarts) {
            sb.append('|').append(slotStart.toString());
        }
        return sha256(sb.toString());
    }

    public static byte[] hashCancelBookingRequest(Long userId, Long bookingId) {
        String raw = "BOOKING_CANCEL|" + userId + '|' + bookingId;
        return sha256(raw);
    }

    /**
     * 基于客户端取消请求幂等键生成确定性内部退款幂等键，保证同一取消请求重试幂等、不同取消请求隔离。
     */
    public static String deriveInternalRefundKey(Long bookingId, String clientIdempotencyKey) {
        byte[] digest = sha256(bookingId + "|" + clientIdempotencyKey);
        StringBuilder hex = new StringBuilder(32);
        for (int i = 0; i < 16; i++) {
            hex.append(String.format("%02x", digest[i]));
        }
        return "bk-refund:" + bookingId + ":" + hex;
    }

    private static byte[] sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(raw.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
