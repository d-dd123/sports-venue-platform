package com.sportsvenue.order.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("order_idempotency")
public class OrderIdempotencyEntity {

    private String scopeType;
    private Long scopeId;
    private String idempotencyKey;
    private byte[] requestHash;
    private String operationStatus;
    private Long resultRefId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime expiresAt;
}
