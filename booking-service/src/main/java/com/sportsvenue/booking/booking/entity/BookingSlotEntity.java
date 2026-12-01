package com.sportsvenue.booking.booking.entity;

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
@TableName("booking_slot")
public class BookingSlotEntity {

    @TableId(value = "booking_slot_id", type = IdType.INPUT)
    private Long bookingSlotId;
    private Long bookingId;
    private Long courtId;
    private LocalDateTime slotStartAtUtc;
    private BigDecimal unitAmount;
    private LocalDateTime createdAt;
}
