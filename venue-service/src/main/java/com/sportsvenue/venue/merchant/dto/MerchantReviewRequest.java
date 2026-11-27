package com.sportsvenue.venue.merchant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 平台管理员审核商家入驻申请请求模型，对应 OpenAPI 的 MerchantReviewRequest。
 */
public record MerchantReviewRequest(
        @NotBlank(message = "审核决定不能为空")
        @Pattern(regexp = "APPROVE|REJECT", message = "decision 仅支持 APPROVE 或 REJECT")
        String decision,

        @NotBlank(message = "审核说明不能为空")
        @Size(max = 512, message = "审核说明长度不能超过 512 个字符")
        String reason
) {
}
