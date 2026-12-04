package com.sportsvenue.order.outbox.constant;

/**
 * 订单事件发件箱事件类型与聚合类型常量。
 */
public final class OutboxEventType {

    public static final String AGGREGATE_TYPE_ORDER = "ORDER";
    public static final String ORDER_PAID = "OrderPaid";
    public static final String ORDER_CLOSED = "OrderClosed";
    public static final String ORDER_REFUNDED = "ORDER_REFUNDED";

    private OutboxEventType() {
    }

    public static String orderPaidEventId(Long orderId) {
        return "ORDER_PAID:" + orderId;
    }

    public static String orderClosedEventId(Long orderId) {
        return "ORDER_CLOSED:" + orderId;
    }

    public static String orderRefundedEventId(Long orderId) {
        return "ORDER_REFUNDED:" + orderId;
    }
}
