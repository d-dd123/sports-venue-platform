package com.sportsvenue.venue.court.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改场地信息请求体，对应 OpenAPI 的 CourtUpdateRequest。
 */
public record CourtUpdateRequest(
        @NotBlank(message = "运动类型不能为空")
        String sportType,

        @Size(max = 48, message = "场地编号长度不能超过 48 个字符")
        String courtCode
) {
}
