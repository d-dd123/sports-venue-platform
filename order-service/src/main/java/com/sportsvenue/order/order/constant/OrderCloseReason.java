package com.sportsvenue.order.order.constant;

/**
 * 订单关闭原因常量，对应 orders.close_reason。
 */
public final class OrderCloseReason {

    public static final String USER_CANCEL = "USER_CANCEL";
    public static final String TIMEOUT = "TIMEOUT";

    private OrderCloseReason() {
    }
}
