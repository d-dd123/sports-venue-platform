package com.sportsvenue.order.order.entity;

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
@TableName("orders")
public class OrderEntity {

    @TableId(value = "order_id", type = IdType.INPUT)
    private Long orderId;
    private String orderNo;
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
    private LocalDateTime paymentDeadline;
    private BigDecimal totalAmount;
    private String orderStatus;
    private String refundStatus;
    private BigDecimal refundedAmount;
    private String closeReason;
    private LocalDateTime paidAt;
    private LocalDateTime refundedAt;
    private LocalDateTime closedAt;
    private LocalDateTime createdAt;
    private String updatedByType;
    private Long updatedById;
    private LocalDateTime updatedAt;
    private Long version;
}
