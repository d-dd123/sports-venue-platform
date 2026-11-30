package com.sportsvenue.order.payment.constant;

/**
 * 支付尝试结果常量，对应 payment_record.payment_status。
 */
public final class PaymentStatus {

    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String REJECTED = "REJECTED";
    public static final String LATE = "LATE";

    private PaymentStatus() {
    }
}
