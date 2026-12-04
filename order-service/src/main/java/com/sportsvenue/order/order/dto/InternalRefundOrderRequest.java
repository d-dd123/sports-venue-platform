package com.sportsvenue.order.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 内部全额退款请求，对应 OpenAPI 的 InternalRefundOrderRequest。
 */
public record InternalRefundOrderRequest(
        @NotBlank(message = "bookingId 不能为空")
        String bookingId,
        @NotBlank(message = "userId 不能为空")
        String userId,
        @Size(max = 128, message = "reason 长度不能超过 128 个字符")
        String reason
) {
}
