package com.sportsvenue.booking.booking.dto;

import com.sportsvenue.booking.booking.entity.BookingEntity;
import com.sportsvenue.booking.booking.entity.BookingSlotEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 创建预约响应载荷（涵盖 200 待支付与 202 处理中），对应 OpenAPI 的 BookingCreateResult。
 */
public record BookingCreateResult(
        String bookingId,
        String bookingStatus,
        String orderId,
        String orderNo,
        Instant paymentDeadline,
        String venueId,
        String courtId,
        String venueNameSnapshot,
        String courtCodeSnapshot,
        String sportTypeSnapshot,
        LocalDate businessDate,
        String venueZoneId,
        int slotCount,
        BigDecimal quotedTotalAmount,
        Instant holdExpiresAt,
        List<BookingSlotItem> slots
) {

    public static BookingCreateResult from(
            BookingEntity entity,
            List<BookingSlotEntity> slotEntities,
            String orderNo,
            Instant paymentDeadline
    ) {
        List<BookingSlotItem> slotItems = slotEntities == null
                ? List.of()
                : slotEntities.stream().map(BookingSlotItem::from).toList();
        return new BookingCreateResult(
                entity.getBookingId().toString(),
                entity.getBookingStatus(),
                entity.getOrderId() == null ? null : entity.getOrderId().toString(),
                orderNo,
                paymentDeadline,
                entity.getVenueId().toString(),
                entity.getCourtId().toString(),
                entity.getVenueNameSnapshot(),
                entity.getCourtCodeSnapshot(),
                entity.getSportTypeSnapshot(),
                entity.getBusinessDate(),
                entity.getVenueZoneId(),
                entity.getSlotCount(),
                entity.getQuotedTotalAmount(),
                entity.getHoldExpiresAt().toInstant(ZoneOffset.UTC),
                slotItems
        );
    }
}
