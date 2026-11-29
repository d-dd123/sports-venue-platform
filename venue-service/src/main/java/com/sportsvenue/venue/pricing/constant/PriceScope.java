package com.sportsvenue.venue.pricing.constant;

import java.util.Set;

/**
 * 价格规则范围常量，与数据库 price_rule.price_scope 约束一致。
 */
public final class PriceScope {

    public static final String SPORT_TYPE = "SPORT_TYPE";
    public static final String COURT = "COURT";

    public static final Set<String> ALL = Set.of(SPORT_TYPE, COURT);

    private PriceScope() {
    }
}
