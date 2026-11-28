package com.sportsvenue.venue.schedule.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 单个星期营业配置输入，对应 OpenAPI 的 ScheduleItemInput。
 */
public record ScheduleItemInput(
        @NotNull(message = "星期不能为空")
        @Min(value = 1, message = "星期必须在 1 到 7 之间")
        @Max(value = 7, message = "星期必须在 1 到 7 之间")
        Integer weekday,

        @NotNull(message = "营业状态不能为空")
        Boolean isOpen,

        String openTime,
        String closeTime
) {
}
