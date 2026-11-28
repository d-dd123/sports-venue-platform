package com.sportsvenue.venue.court.constant;

import java.util.Set;

/**
 * 场地状态常量，与数据库 court.court_status 约束一致。
 */
public final class CourtStatus {

    public static final String ACTIVE = "ACTIVE";
    public static final String DISABLED = "DISABLED";

    public static final Set<String> ALL = Set.of(ACTIVE, DISABLED);

    private CourtStatus() {
    }
}
