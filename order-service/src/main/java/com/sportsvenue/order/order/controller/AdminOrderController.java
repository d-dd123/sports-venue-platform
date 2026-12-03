package com.sportsvenue.order.order.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.order.order.dto.OrderDetail;
import com.sportsvenue.order.order.dto.OrderSummary;
import com.sportsvenue.order.order.service.OrderService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台管理员只读订单查询接口（需 PLATFORM_ADMIN 角色）。
 */
@RestController
@RequestMapping("/api/admin/orders")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class AdminOrderController {

    private final OrderService orderService;

    public AdminOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public ApiResult<PageResult<OrderSummary>> listAdminOrders(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String merchantId,
            @RequestParam(required = false) String venueId,
            @RequestParam(required = false) String businessDate
    ) {
        return ApiResult.success(orderService.listAdminOrders(
                page, pageSize, status, orderNo, userId, merchantId, venueId, businessDate
        ));
    }

    @GetMapping("/{orderId}")
    public ApiResult<OrderDetail> getAdminOrderDetail(@PathVariable String orderId) {
        return ApiResult.success(orderService.getAdminOrderDetail(orderId));
    }
}
