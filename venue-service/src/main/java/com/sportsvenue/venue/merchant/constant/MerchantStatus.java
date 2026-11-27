package com.sportsvenue.venue.merchant.constant;

import java.util.Set;

/**
 * merchant.merchant_status 商家主体状态常量。
 */
public final class MerchantStatus {

    public static final String PENDING = "PENDING";
    public static final String ACTIVE = "ACTIVE";
    public static final String REJECTED = "REJECTED";
    public static final String DISABLED = "DISABLED";

    public static final Set<String> ALL = Set.of(PENDING, ACTIVE, REJECTED, DISABLED);

    private MerchantStatus() {
    }
}
