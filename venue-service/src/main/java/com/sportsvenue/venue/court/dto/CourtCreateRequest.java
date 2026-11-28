package com.sportsvenue.venue.court.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 新增场地请求体，对应 OpenAPI 的 CourtCreateRequest（编号由服务端按 01、02 递增自动生成）。
 */
public record CourtCreateRequest(
        @NotBlank(message = "运动类型不能为空")
        String sportType
) {
}
