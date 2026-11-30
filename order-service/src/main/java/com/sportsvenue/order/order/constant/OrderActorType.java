package com.sportsvenue.order.order.constant;

/**
 * 订单操作主体类型常量，对应 orders.updated_by_type。
 */
public final class OrderActorType {

    public static final String USER = "USER";
    public static final String ADMIN = "ADMIN";
    public static final String SYSTEM = "SYSTEM";

    private OrderActorType() {
    }
}
