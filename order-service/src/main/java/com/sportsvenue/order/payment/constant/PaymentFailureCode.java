package com.sportsvenue.order.payment.constant;

/**
 * 支付尝试失败/拒绝原因编码常量，对应 payment_record.failure_code。
 */
public final class PaymentFailureCode {

    public static final String ORDER_ALREADY_PAID = "ORDER_ALREADY_PAID";
    public static final String ORDER_TIMEOUT_CLOSED = "ORDER_TIMEOUT_CLOSED";
    public static final String ORDER_CLOSED = "ORDER_CLOSED";
    public static final String ORDER_PAYMENT_EXPIRED = "ORDER_PAYMENT_EXPIRED";
    public static final String PAYMENT_AMOUNT_MISMATCH = "PAYMENT_AMOUNT_MISMATCH";

    private PaymentFailureCode() {
    }
}
