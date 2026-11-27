package com.sportsvenue.venue.merchant.dto;

import com.sportsvenue.venue.merchant.entity.MerchantEntity;

import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 商家主体与入驻申请视图，对应 OpenAPI 的 MerchantApplication。
 */
public record MerchantApplication(
        String merchantId,
        String applicantUserId,
        String businessName,
        String contactName,
        String contactPhone,
        String merchantStatus,
        String reviewReason,
        Instant createdAt,
        Instant updatedAt
) {

    public static MerchantApplication from(MerchantEntity entity) {
        return new MerchantApplication(
                entity.getMerchantId().toString(),
                entity.getApplicantUserId().toString(),
                entity.getBusinessName(),
                entity.getContactName(),
                entity.getContactPhone(),
                entity.getMerchantStatus(),
                entity.getReviewReason(),
                entity.getCreatedAt() == null ? null : entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt() == null ? null : entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
