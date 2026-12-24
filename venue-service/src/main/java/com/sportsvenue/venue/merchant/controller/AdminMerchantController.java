package com.sportsvenue.venue.merchant.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.venue.merchant.dto.MerchantApplication;
import com.sportsvenue.venue.merchant.dto.MerchantReviewRequest;
import com.sportsvenue.venue.merchant.dto.MerchantStatusUpdateRequest;
import com.sportsvenue.venue.merchant.service.MerchantService;
import com.sportsvenue.common.response.PageResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台管理员商家入驻审核与主体状态管理控制器（由 common.auth 自动拦截 /api/admin/** 要求 PLATFORM_ADMIN）。
 */
@Validated
@RestController
@RequestMapping("/api/admin")
public class AdminMerchantController {

    private final MerchantService merchantService;

    public AdminMerchantController(MerchantService merchantService) {
        this.merchantService = merchantService;
    }

    /**
     * 分页查询商家入驻申请列表（GET /api/admin/merchant-applications）。
     */
    @GetMapping("/merchant-applications")
    public ResponseEntity<ApiResult<PageResult<MerchantApplication>>> listApplications(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize,
            @RequestParam(required = false) String status
    ) {
        PageResult<MerchantApplication> result = merchantService.listApplications(page, pageSize, status);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 审核商家入驻申请（POST /api/admin/merchant-applications/{merchantId}/review）。
     */
    @PostMapping("/merchant-applications/{merchantId}/review")
    public ResponseEntity<ApiResult<MerchantApplication>> reviewApplication(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long merchantId,
            @Valid @RequestBody MerchantReviewRequest request
    ) {
        MerchantApplication result = merchantService.reviewApplication(admin, merchantId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 停用或恢复商家主体状态（PATCH /api/admin/merchants/{merchantId}/status）。
     */
    @PatchMapping("/merchants/{merchantId}/status")
    public ResponseEntity<ApiResult<MerchantApplication>> updateMerchantStatus(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long merchantId,
            @Valid @RequestBody MerchantStatusUpdateRequest request
    ) {
        MerchantApplication result = merchantService.updateMerchantStatus(admin, merchantId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
