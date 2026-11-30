package com.sportsvenue.order.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("order_price_snapshot")
public class OrderPriceSnapshotEntity {

    @TableId(value = "snapshot_id", type = IdType.INPUT)
    private Long snapshotId;
    private Long orderId;
    private Long bookingSlotId;
    private Long courtId;
    private LocalDateTime slotStartAtUtc;
    private BigDecimal unitAmount;
    private LocalDateTime createdAt;
}
