package com.sportsvenue.venue.appeal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 商家提交治理申诉请求模型，对应 OpenAPI 的 GovernanceAppealCreateRequest。
 */
public record GovernanceAppealCreateRequest(
        @NotBlank(message = "申诉目标类型不能为空")
        @Pattern(regexp = "MERCHANT|VENUE", message = "targetType 仅支持 MERCHANT 或 VENUE")
        String targetType,

        Long venueId,

        @NotBlank(message = "申诉与整改说明不能为空")
        @Size(max = 512, message = "申诉与整改说明长度不能超过 512 个字符")
        String appealContent,

        @Size(max = 64, message = "联系人姓名长度不能超过 64 个字符")
        String contactName,

        @Size(max = 32, message = "联系电话长度不能超过 32 个字符")
        String contactPhone
) {
}
