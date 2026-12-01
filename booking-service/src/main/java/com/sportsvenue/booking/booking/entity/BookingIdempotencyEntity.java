package com.sportsvenue.booking.booking.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("booking_idempotency")
public class BookingIdempotencyEntity {

    private Long userId;
    private String idempotencyKey;
    private byte[] requestHash;
    private Long bookingId;
    private String operationStatus;
    private String resultCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
    private LocalDateTime expiresAt;
}
