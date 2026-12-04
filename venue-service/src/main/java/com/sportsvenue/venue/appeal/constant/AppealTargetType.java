package com.sportsvenue.venue.appeal.constant;

import java.util.Set;

/**
 * 治理申诉目标类型常量。
 */
public final class AppealTargetType {

    public static final String MERCHANT = "MERCHANT";
    public static final String VENUE = "VENUE";

    public static final Set<String> ALL = Set.of(MERCHANT, VENUE);

    private AppealTargetType() {
    }
}
