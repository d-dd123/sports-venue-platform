package com.sportsvenue.venue.venue.dto;

import com.sportsvenue.venue.venue.entity.VenueEntity;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 场馆摘要视图，对应 OpenAPI 的 VenueSummary。
 */
public record VenueSummary(
        String venueId,
        String merchantId,
        String merchantName,
        String venueName,
        List<String> sportTypes,
        String description,
        String contactPhone,
        String province,
        String city,
        String district,
        String address,
        String zoneId,
        String reviewStatus,
        String venueStatus,
        String statusReason,
        Instant createdAt,
        Instant updatedAt
) {

    public static VenueSummary from(VenueEntity entity, String merchantName, List<String> sportTypes) {
        return new VenueSummary(
                entity.getVenueId().toString(),
                entity.getMerchantId().toString(),
                merchantName == null ? "" : merchantName,
                entity.getVenueName(),
                List.copyOf(sportTypes),
                entity.getDescription() == null ? "" : entity.getDescription(),
                entity.getContactPhone(),
                entity.getProvince(),
                entity.getCity(),
                entity.getDistrict() == null ? "" : entity.getDistrict(),
                entity.getAddress(),
                entity.getZoneId(),
                entity.getReviewStatus(),
                entity.getVenueStatus(),
                entity.getStatusReason(),
                entity.getCreatedAt() == null ? null : entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt() == null ? null : entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
