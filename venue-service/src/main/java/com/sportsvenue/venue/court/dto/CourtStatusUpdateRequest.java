package com.sportsvenue.venue.court.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 启用或停用场地请求体，对应 OpenAPI 的 CourtStatusUpdateRequest。
 */
public record CourtStatusUpdateRequest(
        @NotBlank(message = "场地状态不能为空")
        @Pattern(regexp = "^(ACTIVE|DISABLED)$", message = "场地状态仅支持 ACTIVE 或 DISABLED")
        String courtStatus
) {
}
