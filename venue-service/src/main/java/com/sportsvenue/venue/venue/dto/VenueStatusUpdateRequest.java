package com.sportsvenue.venue.venue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 商家切换场馆运营状态请求体，对应 OpenAPI 的 VenueStatusUpdateRequest。
 */
public record VenueStatusUpdateRequest(
        @NotBlank(message = "目标运营状态不能为空")
        @Pattern(regexp = "^(OFFLINE|OPEN|PAUSED)$", message = "运营状态仅支持 OFFLINE、OPEN 或 PAUSED")
        String venueStatus
) {
}
