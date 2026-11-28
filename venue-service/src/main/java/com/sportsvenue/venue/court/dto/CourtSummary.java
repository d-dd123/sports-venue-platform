package com.sportsvenue.venue.court.dto;

import com.sportsvenue.venue.court.entity.CourtEntity;

import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 场地摘要视图，对应 OpenAPI 的 CourtSummary。
 */
public record CourtSummary(
        String courtId,
        String venueId,
        String courtCode,
        String sportType,
        String courtStatus,
        Instant createdAt,
        Instant updatedAt
) {

    public static CourtSummary from(CourtEntity entity) {
        return new CourtSummary(
                entity.getCourtId().toString(),
                entity.getVenueId().toString(),
                entity.getCourtCode(),
                entity.getSportType(),
                entity.getCourtStatus(),
                entity.getCreatedAt() == null ? null : entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt() == null ? null : entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
