package com.sportsvenue.order.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 服务间内部建单请求，对应 OpenAPI 的 InternalCreateOrderRequest。
 */
public record InternalCreateOrderRequest(
        @NotBlank(message = "bookingId 不能为空")
        String bookingId,
        @NotBlank(message = "userId 不能为空")
        String userId,
        @NotBlank(message = "venueId 不能为空")
        String venueId,
        @NotBlank(message = "courtId 不能为空")
        String courtId,
        @NotBlank(message = "merchantIdSnapshot 不能为空")
        String merchantIdSnapshot,
        @NotBlank(message = "venueNameSnapshot 不能为空")
        @Size(max = 160, message = "venueNameSnapshot 长度不能超过 160")
        String venueNameSnapshot,
        @NotBlank(message = "courtCodeSnapshot 不能为空")
        @Size(max = 48, message = "courtCodeSnapshot 长度不能超过 48")
        String courtCodeSnapshot,
        @NotBlank(message = "sportTypeSnapshot 不能为空")
        String sportTypeSnapshot,
        @NotNull(message = "businessDate 不能为空")
        LocalDate businessDate,
        @NotBlank(message = "venueZoneId 不能为空")
        @Size(max = 64, message = "venueZoneId 长度不能超过 64")
        String venueZoneId,
        @NotNull(message = "totalAmount 不能为空")
        @DecimalMin(value = "0.00", message = "totalAmount 不能为负数")
        @DecimalMax(value = "9999999999.99", message = "totalAmount 超出有效人民币金额范围")
        BigDecimal totalAmount,
        @NotEmpty(message = "slots 不能为空")
        @Size(min = 1, max = 4, message = "slots 数量须在 1 到 4 之间")
        @Valid
        List<InternalOrderSlotRequest> slots
) {
}
