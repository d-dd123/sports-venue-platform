package com.sportsvenue.venue.schedule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("special_date_rule")
public class SpecialDateRuleEntity {

    @TableId(value = "special_rule_id", type = IdType.ASSIGN_ID)
    private Long specialRuleId;

    private Long venueId;
    private LocalDate businessDate;
    private Integer isOpen;
    private LocalTime openTime;
    private LocalTime closeTime;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
