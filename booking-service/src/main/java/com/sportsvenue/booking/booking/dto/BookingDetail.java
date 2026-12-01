package com.sportsvenue.booking.booking.dto;

import com.sportsvenue.booking.booking.entity.BookingEntity;
import com.sportsvenue.booking.booking.entity.BookingSlotEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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
                entity.getOrderId() == null ? null : entity.getOrderId().toString(),
                entity.getBookingStatus(),
                entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt().toInstant(ZoneOffset.UTC),
                slotItems
        );
    }
}
