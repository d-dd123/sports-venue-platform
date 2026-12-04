package com.sportsvenue.booking.booking.constant;

/**
 * 预约生命周期状态常量，对应 booking.booking_status。
 */
public final class BookingStatus {

    public static final String CREATING = "CREATING";
    public static final String ORDER_PENDING = "ORDER_PENDING";
    public static final String PENDING_PAYMENT = "PENDING_PAYMENT";
    public static final String CONFIRMING = "CONFIRMING";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String CANCEL_PENDING = "CANCEL_PENDING";
    public static final String RELEASING = "RELEASING";
    public static final String CANCELLED = "CANCELLED";
    public static final String EXPIRED = "EXPIRED";
    public static final String CREATE_FAILED = "CREATE_FAILED";

    private BookingStatus() {
    }
}
