package com.sportsvenue.order.order.constant;

/**
 * 订单权威状态常量，对应 orders.order_status。
 */
public final class OrderStatus {

    public static final String PENDING_PAYMENT = "PENDING_PAYMENT";
    public static final String PAID = "PAID";
    public static final String CLOSED = "CLOSED";

    private OrderStatus() {
    }
}
