package com.sportsvenue.booking.occupancy.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("occupancy_slot")
public class OccupancySlotEntity {

    private Long courtId;
    private LocalDateTime slotStartAtUtc;
    private LocalDate businessDate;
    private Long bookingId;
    private String occupancyStatus;
    private LocalDateTime holdExpiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
