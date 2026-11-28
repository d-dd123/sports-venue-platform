package com.sportsvenue.venue.venue.constant;

import java.util.Set;

/**
 * 场馆审核状态常量，与数据库 venue.review_status 约束一致。
 */
public final class VenueReviewStatus {

    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";

    public static final Set<String> ALL = Set.of(PENDING, APPROVED, REJECTED);

    private VenueReviewStatus() {
    }
}
