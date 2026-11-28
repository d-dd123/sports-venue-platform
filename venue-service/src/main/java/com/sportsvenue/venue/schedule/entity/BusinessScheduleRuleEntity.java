package com.sportsvenue.venue.schedule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("business_schedule_rule")
public class BusinessScheduleRuleEntity {

    @TableId(value = "schedule_id", type = IdType.ASSIGN_ID)
    private Long scheduleId;

    private Long venueId;
    private Integer weekday;
    private Integer isOpen;
    private LocalTime openTime;
    private LocalTime closeTime;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
