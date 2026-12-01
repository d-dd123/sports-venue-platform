package com.sportsvenue.booking.booking.constant;

/**
 * 预约提交幂等处理状态常量，对应 booking_idempotency.operation_status。
 */
public final class BookingIdempotencyStatus {

    public static final String PROCESSING = "PROCESSING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";
    public static final String COMPENSATING = "COMPENSATING";

    private BookingIdempotencyStatus() {
    }
}
