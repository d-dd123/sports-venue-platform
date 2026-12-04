package com.sportsvenue.booking.booking.dto;

import com.sportsvenue.booking.booking.entity.BookingEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * 预约摘要视图，对应 OpenAPI 的 BookingSummary。
 */
public record BookingSummary(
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
        BigDecimal quotedTotalAmount,
        Instant holdExpiresAt,
        Instant cancelDeadlineAt,
        String orderId,
        String bookingStatus,
        Instant createdAt,
        Instant updatedAt
) {

    public static BookingSummary from(BookingEntity entity) {
        return new BookingSummary(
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
                entity.getQuotedTotalAmount(),
                entity.getHoldExpiresAt().toInstant(ZoneOffset.UTC),
                entity.getCancelDeadlineAt() == null ? null : entity.getCancelDeadlineAt().toInstant(ZoneOffset.UTC),
                entity.getOrderId() == null ? null : entity.getOrderId().toString(),
                entity.getBookingStatus(),
                entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
