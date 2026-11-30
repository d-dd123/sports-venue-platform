package com.sportsvenue.order.order.constant;

/**
 * 订单幂等处理状态常量，对应 order_idempotency.operation_status。
 */
public final class OrderIdempotencyStatus {

    public static final String PROCESSING = "PROCESSING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";

    private OrderIdempotencyStatus() {
    }
}
