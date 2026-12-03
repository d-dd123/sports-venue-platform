package com.sportsvenue.order.order.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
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
 * 商家订单只读查询接口（需 MERCHANT 角色，按建单时 merchant_id_snapshot 过滤）。
 */
@RestController
@RequestMapping("/api/merchant/orders")
@PreAuthorize("hasRole('MERCHANT')")
public class MerchantOrderController {

    private final OrderService orderService;

    public MerchantOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public ApiResult<PageResult<OrderSummary>> listMerchantOrders(
            @CurrentUser AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String venueId,
            @RequestParam(required = false) String businessDate
    ) {
        return ApiResult.success(orderService.listMerchantOrders(
                currentUser, page, pageSize, status, venueId, businessDate
        ));
    }

    @GetMapping("/{orderId}")
    public ApiResult<OrderDetail> getMerchantOrderDetail(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable String orderId
    ) {
        return ApiResult.success(orderService.getMerchantOrderDetail(currentUser, orderId));
    }
}
