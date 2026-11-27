package com.sportsvenue.venue.merchant.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.venue.merchant.dto.MerchantApplication;
import com.sportsvenue.venue.merchant.dto.MerchantApplicationRequest;
import com.sportsvenue.venue.merchant.service.MerchantService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 普通用户商家入驻申请控制器。
 */
@RestController
@RequestMapping("/api/merchants/applications")
public class MerchantApplicationController {

    private final MerchantService merchantService;

    public MerchantApplicationController(MerchantService merchantService) {
        this.merchantService = merchantService;
    }

    /**
     * 提交或驳回后修改重申商家入驻申请（POST /api/merchants/applications）。
     */
    @PostMapping
    public ResponseEntity<ApiResult<MerchantApplication>> submitApplication(
            @CurrentUser AuthenticatedUser currentUser,
            @Valid @RequestBody MerchantApplicationRequest request
    ) {
        MerchantApplication result = merchantService.submitApplication(currentUser, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 查询当前登录用户的商家申请或主体状态（GET /api/merchants/applications/me）。
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResult<MerchantApplication>> getMyApplication(
            @CurrentUser AuthenticatedUser currentUser
    ) {
        MerchantApplication result = merchantService.getMyApplication(currentUser);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
