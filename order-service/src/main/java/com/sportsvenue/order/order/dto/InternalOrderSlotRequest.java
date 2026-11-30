package com.sportsvenue.order.order.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 内部建单请求中的逐片明细，对应 OpenAPI 的 InternalOrderSlotRequest。
 */
public record InternalOrderSlotRequest(
        @NotBlank(message = "bookingSlotId 不能为空")
        String bookingSlotId,
        @NotBlank(message = "courtId 不能为空")
        String courtId,
        @NotNull(message = "slotStartAtUtc 不能为空")
        Instant slotStartAtUtc,
        @NotNull(message = "unitAmount 不能为空")
        @DecimalMin(value = "0.00", message = "unitAmount 不能为负数")
        BigDecimal unitAmount
) {
}
