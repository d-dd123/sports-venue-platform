package com.sportsvenue.booking.booking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("booking")
public class BookingEntity {

    @TableId(value = "booking_id", type = IdType.INPUT)
    private Long bookingId;
    private Long userId;
    private Long venueId;
    private Long courtId;
    private Long merchantIdSnapshot;
    private String venueNameSnapshot;
    private String courtCodeSnapshot;
    private String sportTypeSnapshot;
    private LocalDate businessDate;
    private String venueZoneId;
    private Integer slotCount;
    private BigDecimal quotedTotalAmount;
    private LocalDateTime holdExpiresAt;
    private LocalDateTime cancelDeadlineAt;
    private Long orderId;
    private String bookingStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
