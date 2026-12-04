package com.sportsvenue.order.refund.entity;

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
@TableName("refund_record")
public class RefundRecordEntity {

    @TableId(value = "refund_id", type = IdType.INPUT)
    private Long refundId;
    private String refundNo;
    private Long orderId;
    private Long bookingId;
    private Long paymentId;
    private String refundRequestKey;
    private String refundChannel;
    private BigDecimal amount;
    private String refundStatus;
    private Long successfulOrderGuard;
    private String reason;
    private LocalDateTime requestedAt;
    private LocalDateTime completedAt;
    private String failureCode;
    private LocalDateTime createdAt;
}
