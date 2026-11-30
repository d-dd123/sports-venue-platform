package com.sportsvenue.order.order.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.order.order.dto.OrderDetail;
import com.sportsvenue.order.order.service.OrderService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户订单公开接口（当前阶段提供本人订单详情查询）。
 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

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
}
