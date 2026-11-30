package com.sportsvenue.order.order.dto;

import com.sportsvenue.order.order.entity.OrderPriceSnapshotEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 订单逐片不可变价格快照视图，对应 OpenAPI 的 OrderPriceSnapshotItem。
 */
public record OrderPriceSnapshotItem(
        String snapshotId,
        String bookingSlotId,
        String courtId,
        Instant slotStartAtUtc,
        Instant slotEndAtUtc,
        BigDecimal unitAmount
) {

    public static OrderPriceSnapshotItem from(OrderPriceSnapshotEntity entity) {
        Instant startAtUtc = entity.getSlotStartAtUtc().toInstant(ZoneOffset.UTC);
        return new OrderPriceSnapshotItem(
                entity.getSnapshotId().toString(),
                entity.getBookingSlotId().toString(),
                entity.getCourtId().toString(),
                startAtUtc,
                startAtUtc.plusSeconds(3600),
                entity.getUnitAmount()
        );
    }
}
