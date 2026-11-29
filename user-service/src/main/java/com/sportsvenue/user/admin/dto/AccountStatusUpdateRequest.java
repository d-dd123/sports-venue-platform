package com.sportsvenue.user.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 平台管理员启停账号请求模型，对应 OpenAPI 的 AccountStatusUpdateRequest。
 */
public record AccountStatusUpdateRequest(
        @NotBlank(message = "accountStatus 不能为空")
        String accountStatus,
        @NotBlank(message = "reason 不能为空")
        @Size(max = 256, message = "reason 长度不能超过 256 个字符")
        String reason
) {
}
