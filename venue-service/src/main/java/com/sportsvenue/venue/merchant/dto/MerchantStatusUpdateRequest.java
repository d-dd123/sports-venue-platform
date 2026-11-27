package com.sportsvenue.venue.merchant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 平台管理员停用或恢复商家主体状态请求模型，对应 OpenAPI 的 MerchantStatusUpdateRequest。
 */
public record MerchantStatusUpdateRequest(
        @NotBlank(message = "目标商家状态不能为空")
        @Pattern(regexp = "ACTIVE|DISABLED", message = "merchantStatus 仅支持 ACTIVE 或 DISABLED")
        String merchantStatus,

        @NotBlank(message = "操作原因不能为空")
        @Size(max = 512, message = "操作原因长度不能超过 512 个字符")
        String reason
) {
}
