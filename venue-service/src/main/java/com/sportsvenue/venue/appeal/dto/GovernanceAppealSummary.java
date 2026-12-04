package com.sportsvenue.venue.appeal.dto;

import com.sportsvenue.venue.appeal.constant.AppealTargetType;
import com.sportsvenue.venue.appeal.entity.GovernanceAppealEntity;

import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 治理申诉记录摘要与详情模型，对应 OpenAPI 的 GovernanceAppealSummary。
 */
public record GovernanceAppealSummary(
        String appealId,
        String targetType,
        String targetId,
        String targetName,
        String merchantId,
        String merchantName,
        String venueId,
        String venueName,
        String submittedByUserId,
        String appealStatus,
        String reasonSnapshot,
        String appealContent,
        String contactName,
        String contactPhone,
        String reviewedByUserId,
        String reviewReason,
        Instant reviewedAt,
        Instant createdAt,
        Instant updatedAt
) {

    public static GovernanceAppealSummary from(
            GovernanceAppealEntity entity,
            String merchantName,
            String venueName
    ) {
        String safeMerchantName = merchantName == null ? "" : merchantName;
        String safeVenueName = entity.getVenueId() == null ? null : (venueName == null ? "" : venueName);
        String resolvedTargetName = AppealTargetType.VENUE.equals(entity.getTargetType())
                ? (safeVenueName == null ? "" : safeVenueName)
                : safeMerchantName;
        return new GovernanceAppealSummary(
                entity.getAppealId().toString(),
                entity.getTargetType(),
                entity.getTargetId().toString(),
                resolvedTargetName,
                entity.getMerchantId().toString(),
                safeMerchantName,
                entity.getVenueId() == null ? null : entity.getVenueId().toString(),
                safeVenueName,
                entity.getSubmittedByUserId().toString(),
                entity.getAppealStatus(),
                entity.getReasonSnapshot(),
                entity.getAppealContent(),
                entity.getContactName(),
                entity.getContactPhone(),
                entity.getReviewedByUserId() == null ? null : entity.getReviewedByUserId().toString(),
                entity.getReviewReason(),
                entity.getReviewedAt() == null ? null : entity.getReviewedAt().toInstant(ZoneOffset.UTC),
                entity.getCreatedAt() == null ? null : entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt() == null ? null : entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
