package com.sportsvenue.venue.pricing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("price_rule")
public class PriceRuleEntity {

    @TableId(value = "price_rule_id", type = IdType.ASSIGN_ID)
    private Long priceRuleId;

    private Long venueId;
    private String priceScope;
    private String sportType;
    private Long courtId;
    private String calendarScope;
    private Integer weekday;
    private LocalDate businessDate;
    private LocalTime startTime;
    private LocalTime endTime;
    private BigDecimal amount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
