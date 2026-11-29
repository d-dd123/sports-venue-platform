package com.sportsvenue.user.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 平台管理员授予/撤销平台管理员角色请求模型，对应 OpenAPI 的 PlatformAdminRoleUpdateRequest。
 */
public record PlatformAdminRoleUpdateRequest(
        @NotBlank(message = "assignmentStatus 不能为空")
        String assignmentStatus,
        @NotBlank(message = "reason 不能为空")
        @Size(max = 256, message = "reason 长度不能超过 256 个字符")
        String reason
) {
}
