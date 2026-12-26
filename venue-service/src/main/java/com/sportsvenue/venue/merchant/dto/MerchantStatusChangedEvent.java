package com.sportsvenue.venue.merchant.dto;

/**
 * 商家主体状态变更领域事件（ACTIVE <-> DISABLED），用于同事务内通知场馆域失效旗下场馆缓存。
 */
public record MerchantStatusChangedEvent(
        Long merchantId
) {
}
