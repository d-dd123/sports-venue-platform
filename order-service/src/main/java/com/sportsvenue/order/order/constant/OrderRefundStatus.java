package com.sportsvenue.order.order.constant;

/**
 * 订单退款状态常量，对应 orders.refund_status。
 */
public final class OrderRefundStatus {

    public static final String NONE = "NONE";
    public static final String REFUNDING = "REFUNDING";
    public static final String REFUNDED = "REFUNDED";
    public static final String FAILED = "FAILED";

    private OrderRefundStatus() {
    }
}
