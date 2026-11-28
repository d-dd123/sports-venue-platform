package com.sportsvenue.venue.venue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 平台管理员审核场馆请求体，对应 OpenAPI 的 VenueReviewRequest。
 */
public record VenueReviewRequest(
        @NotBlank(message = "审核结果不能为空")
        @Pattern(regexp = "^(APPROVE|REJECT)$", message = "审核结果仅支持 APPROVE 或 REJECT")
        String decision,

        @NotBlank(message = "审核说明不能为空")
        @Size(max = 512, message = "审核说明长度不能超过 512 个字符")
        String reason
) {
}
