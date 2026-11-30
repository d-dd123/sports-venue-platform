package com.sportsvenue.booking.availability.constant;

/**
 * 场馆时间片不可预约原因编码。
 */
public final class SlotUnavailableReason {

    public static final String VENUE_PAUSED = "VENUE_PAUSED";
    public static final String PAST_SLOT = "PAST_SLOT";
    public static final String NO_PRICE = "NO_PRICE";

    private SlotUnavailableReason() {
    }
}
