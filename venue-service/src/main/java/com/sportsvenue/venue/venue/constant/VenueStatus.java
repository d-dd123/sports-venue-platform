package com.sportsvenue.venue.venue.constant;

import java.util.Set;

/**
 * 场馆运营状态常量，与数据库 venue.venue_status 约束一致。
 */
public final class VenueStatus {

    public static final String OFFLINE = "OFFLINE";
    public static final String OPEN = "OPEN";
    public static final String PAUSED = "PAUSED";
    public static final String FORCED_OFFLINE = "FORCED_OFFLINE";

    public static final Set<String> ALL = Set.of(OFFLINE, OPEN, PAUSED, FORCED_OFFLINE);
    public static final Set<String> MERCHANT_ALLOWED = Set.of(OFFLINE, OPEN, PAUSED);

    private VenueStatus() {
    }
}
