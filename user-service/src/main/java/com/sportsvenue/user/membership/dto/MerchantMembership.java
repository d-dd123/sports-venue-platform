package com.sportsvenue.user.membership.dto;

import com.sportsvenue.user.membership.entity.MerchantMembershipEntity;

import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 商家成员关系视图，对应 OpenAPI 的 MerchantMembership。
 */
public record MerchantMembership(
        String membershipId,
        String userId,
        String merchantId,
        String status,
        Instant createdAt,
        Instant updatedAt
) {

    public static MerchantMembership from(MerchantMembershipEntity entity) {
        return new MerchantMembership(
                entity.getMembershipId().toString(),
                entity.getUserId().toString(),
                entity.getMerchantId().toString(),
                entity.getStatus(),
                entity.getCreatedAt() == null ? null : entity.getCreatedAt().toInstant(ZoneOffset.UTC),
                entity.getUpdatedAt() == null ? null : entity.getUpdatedAt().toInstant(ZoneOffset.UTC)
        );
    }
}
