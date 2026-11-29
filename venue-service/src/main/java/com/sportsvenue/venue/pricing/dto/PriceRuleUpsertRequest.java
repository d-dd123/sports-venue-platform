package com.sportsvenue.venue.pricing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 新增或编辑价格规则请求体，对应 OpenAPI 的 PriceRuleUpsertRequest。
 */
public record PriceRuleUpsertRequest(
        @NotBlank(message = "价格范围不能为空")
        String priceScope,

        String sportType,
        String courtId,

        @NotBlank(message = "日期维度不能为空")
        String calendarScope,

        @Min(value = 1, message = "星期必须在 1 到 7 之间")
        @Max(value = 7, message = "星期必须在 1 到 7 之间")
        Integer weekday,

        LocalDate businessDate,

        @NotBlank(message = "开始时间不能为空")
        String startTime,

        @NotBlank(message = "结束时间不能为空")
        String endTime,

        @NotNull(message = "价格金额不能为空")
        @DecimalMin(value = "0.00", message = "价格金额不能小于 0.00")
        @DecimalMax(value = "99999999.99", message = "价格金额不能超过 99999999.99")
        BigDecimal amount
) {
}
