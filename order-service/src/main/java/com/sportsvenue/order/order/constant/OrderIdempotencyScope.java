package com.sportsvenue.order.order.constant;

/**
 * 订单操作幂等作用域常量，对应 order_idempotency.scope_type。
 */
public final class OrderIdempotencyScope {

    public static final String CREATE = "CREATE";
    public static final String PAY = "PAY";
    public static final String CANCEL = "CANCEL";
    public static final String REFUND = "REFUND";

    private OrderIdempotencyScope() {
    }
}
