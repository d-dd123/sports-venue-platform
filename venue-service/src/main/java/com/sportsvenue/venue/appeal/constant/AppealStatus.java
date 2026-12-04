package com.sportsvenue.venue.appeal.constant;

import java.util.Set;

/**
 * 治理申诉状态常量。
 */
public final class AppealStatus {

    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String CLOSED = "CLOSED";

    public static final Set<String> ALL = Set.of(PENDING, APPROVED, REJECTED, CLOSED);

    private AppealStatus() {
    }
}
