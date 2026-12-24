package com.sportsvenue.booking.booking.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 创建预约请求体，对应 OpenAPI 的 CreateBookingRequest。
 */
public record CreateBookingRequest(
        @NotBlank(message = "venueId 不能为空")
        String venueId,
        @NotBlank(message = "courtId 不能为空")
        String courtId,
        @NotNull(message = "businessDate 不能为空")
        LocalDate businessDate,
        @NotEmpty(message = "slotStartAtUtcList 不能为空")
        @Size(min = 1, max = 4, message = "单次预约仅支持连续 1 到 4 个时间片")
        List<@NotNull(message = "时间片起点不能为空") Instant> slotStartAtUtcList,
        @NotNull(message = "expectedTotalAmount 不能为空")
        @DecimalMin(value = "0.00", message = "expectedTotalAmount 不能为负数")
        @DecimalMax(value = "9999999999.99", message = "expectedTotalAmount 超出有效人民币金额范围")
        BigDecimal expectedTotalAmount
) {
}
