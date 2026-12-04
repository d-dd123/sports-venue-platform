package com.sportsvenue.order.order.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.order.order.dto.InternalCreateOrderRequest;
import com.sportsvenue.order.order.dto.InternalOrderStatusSnapshot;
import com.sportsvenue.order.order.dto.InternalRefundOrderRequest;
import com.sportsvenue.order.order.dto.OrderDetail;
import com.sportsvenue.order.order.dto.OrderRefundResult;
import com.sportsvenue.order.order.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 订单内部协作接口：受 X-Service-Key 保护，仅允许下游微服务调用。
 */
@RestController
@RequestMapping("/internal/orders")
public class InternalOrderController {

    private final OrderService orderService;

    public InternalOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ApiResult<OrderDetail> createOrderInternal(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody InternalCreateOrderRequest request
    ) {
        return ApiResult.success(orderService.createOrderInternal(idempotencyKey, request));
    }

    @GetMapping("/by-booking/{bookingId}")
    public ApiResult<InternalOrderStatusSnapshot> getOrderByBookingIdInternal(
            @PathVariable String bookingId
    ) {
        return ApiResult.success(orderService.getOrderByBookingIdInternal(bookingId));
    }

    @PostMapping("/{orderId}/refund")
    public ApiResult<OrderRefundResult> refundOrderInternal(
            @PathVariable String orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody InternalRefundOrderRequest request
    ) {
        return ApiResult.success(orderService.refundOrderInternal(orderId, idempotencyKey, request));
    }
}
