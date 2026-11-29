package com.sportsvenue.venue.pricing.constant;

import java.util.Set;

/**
 * 价格规则日期维度常量，与数据库 price_rule.calendar_scope 约束一致。
 */
public final class CalendarScope {

    public static final String WEEKLY = "WEEKLY";
    public static final String SPECIAL_DATE = "SPECIAL_DATE";

    public static final Set<String> ALL = Set.of(WEEKLY, SPECIAL_DATE);

    private CalendarScope() {
    }
}
