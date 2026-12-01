package com.sportsvenue.booking.booking.dto;

import com.sportsvenue.booking.booking.entity.BookingSlotEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 预约时间片明细，对应 OpenAPI 的 BookingSlotItem。
 */
public record BookingSlotItem(
        String bookingSlotId,
        String courtId,
        Instant slotStartAtUtc,
        Instant slotEndAtUtc,
        BigDecimal unitAmount
) {

    public static BookingSlotItem from(BookingSlotEntity entity) {
        Instant startAtUtc = entity.getSlotStartAtUtc().toInstant(ZoneOffset.UTC);
        return new BookingSlotItem(
                entity.getBookingSlotId().toString(),
                entity.getCourtId().toString(),
                startAtUtc,
                startAtUtc.plusSeconds(3600),
                entity.getUnitAmount()
        );
    }
}
