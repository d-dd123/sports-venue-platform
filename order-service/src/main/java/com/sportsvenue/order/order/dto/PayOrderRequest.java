package com.sportsvenue.order.order.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 模拟支付请求体，对应 OpenAPI 的 PayOrderRequest。
 */
public record PayOrderRequest(
        @NotNull(message = "支付金额不能为空")
        @DecimalMin(value = "0.00", message = "支付金额不能为负数")
        BigDecimal amount
) {
}
