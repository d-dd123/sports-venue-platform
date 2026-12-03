package com.sportsvenue.order.order.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.order.order.dto.OrderDetail;
import com.sportsvenue.order.order.dto.OrderPayResult;
import com.sportsvenue.order.order.dto.PayOrderRequest;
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
 * 用户订单与支付公开接口。
 */
@RestController
@RequestMapping("/api/orders")
public class  OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/{orderId}")
    public ApiResult<OrderDetail> getMyOrderDetail(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable String orderId
    ) {
        return ApiResult.success(orderService.getMyOrderDetail(currentUser, orderId));
    }

    @PostMapping("/{orderId}/pay")
    public ApiResult<OrderPayResult> payOrder(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable String orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PayOrderRequest request
    ) {
        return ApiResult.success(orderService.payOrder(currentUser, orderId, idempotencyKey, request));
    }

    @PostMapping("/{orderId}/cancel")
    public ApiResult<OrderDetail> cancelOrder(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable String orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        return ApiResult.success(orderService.cancelOrder(currentUser, orderId, idempotencyKey));
    }
}
