package com.sportsvenue.venue.schedule.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 整周覆盖保存常规营业排期请求体，对应 OpenAPI 的 WeeklySchedulePutRequest。
 */
public record WeeklySchedulePutRequest(
        @NotNull(message = "排期列表不能为空")
        @Size(min = 7, max = 7, message = "必须完整提交周一至周日共 7 天的排期配置")
        List<@Valid ScheduleItemInput> items
) {
}
