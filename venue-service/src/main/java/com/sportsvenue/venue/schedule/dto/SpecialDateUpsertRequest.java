package com.sportsvenue.venue.schedule.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 特殊日期营业/闭馆规则请求体，对应 OpenAPI 的 SpecialDateUpsertRequest。
 */
public record SpecialDateUpsertRequest(
        @NotNull(message = "营业状态不能为空")
        Boolean isOpen,

        String openTime,
        String closeTime,

        @Size(max = 120, message = "特殊日期说明长度不能超过 120 个字符")
        String remark
) {
}
