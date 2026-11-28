package com.sportsvenue.venue.venue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 平台管理员强制下架场馆请求体，对应 OpenAPI 的 VenueForceOfflineRequest。
 */
public record VenueForceOfflineRequest(
        @NotBlank(message = "强制下架原因不能为空")
        @Size(max = 512, message = "强制下架原因长度不能超过 512 个字符")
        String reason
) {
}
