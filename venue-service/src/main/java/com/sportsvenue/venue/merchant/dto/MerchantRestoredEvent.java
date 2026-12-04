package com.sportsvenue.venue.merchant.dto;

/**
 * 平台将商家主体状态恢复为 ACTIVE 时发布的同步领域事件，供同事务自动关闭待审申诉。
 */
public record MerchantRestoredEvent(
        Long merchantId,
        Long operatorUserId,
        String reason
) {
}
