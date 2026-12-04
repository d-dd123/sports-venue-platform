package com.sportsvenue.venue.venue.dto;

/**
 * 平台将强制下架场馆恢复为 OFFLINE 时发布的同步领域事件，供同事务自动关闭待审申诉。
 */
public record VenueRestoredEvent(
        Long venueId,
        Long operatorUserId,
        String reason
) {
}
