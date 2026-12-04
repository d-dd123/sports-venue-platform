package com.sportsvenue.booking.booking.dto;

import com.sportsvenue.booking.booking.entity.BookingEntity;
import com.sportsvenue.booking.booking.entity.BookingSlotEntity;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 预约详情视图（含时间片明细），对应 OpenAPI 的 BookingDetail。
 */
public record BookingDetail(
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
        Instant updatedAt,
        List<BookingSlotItem> slots
) {

    public static BookingDetail from(BookingEntity entity, List<BookingSlotEntity> slotEntities) {
        List<BookingSlotItem> slotItems = slotEntities == null
                ? List.of()
                : slotEntities.stream().map(BookingSlotItem::from).toList();
        Instant cancelDeadline = entity.getCancelDeadlineAt() == null
                ? deriveFallbackCancelDeadline(entity, slotEntities)
                : entity.getCancelDeadlineAt().toInstant(ZoneOffset.UTC);
        return new BookingDetail(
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
                cancelDeadline,
                entity.getOrderId() == null ? null : entity.getOrderId().toString(),
                entity.getBookingStatus(),
                entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt().toInstant(ZoneOffset.UTC),
                slotItems
        );
    }

    private static Instant deriveFallbackCancelDeadline(BookingEntity entity, List<BookingSlotEntity> slotEntities) {
        if (slotEntities == null || slotEntities.isEmpty()) {
            return null;
        }
        Instant firstSlotStart = slotEntities.get(0).getSlotStartAtUtc().toInstant(ZoneOffset.UTC);
        try {
            ZoneId zoneId = ZoneId.of(entity.getVenueZoneId());
            return firstSlotStart.atZone(zoneId).minusHours(2).toInstant();
        } catch (DateTimeException ex) {
            return firstSlotStart.minusSeconds(7200);
        }
    }
}
