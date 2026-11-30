package com.sportsvenue.order.payment.entity;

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
@TableName("payment_record")
public class PaymentRecordEntity {

    @TableId(value = "payment_id", type = IdType.INPUT)
    private Long paymentId;
    private Long orderId;
    private String paymentRequestKey;
    private BigDecimal amount;
    private String paymentStatus;
    private Long successfulOrderGuard;
    private LocalDateTime requestedAt;
    private LocalDateTime completedAt;
    private String failureCode;
    private LocalDateTime createdAt;
}
