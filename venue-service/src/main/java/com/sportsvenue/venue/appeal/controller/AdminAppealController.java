package com.sportsvenue.venue.appeal.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealReviewRequest;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealSummary;
import com.sportsvenue.venue.appeal.service.GovernanceAppealService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台管理员治理申诉审核控制器（由 common.auth 自动拦截 /api/admin/** 要求 PLATFORM_ADMIN）。
 */
@Validated
@RestController
@RequestMapping("/api/admin/appeals")
public class AdminAppealController {

    private final GovernanceAppealService appealService;

    public AdminAppealController(GovernanceAppealService appealService) {
        this.appealService = appealService;
    }

    /**
     * 平台管理员分页查询治理申诉列表（GET /api/admin/appeals）。
     */
    @GetMapping
    public ResponseEntity<ApiResult<PageResult<GovernanceAppealSummary>>> listAppeals(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(required = false) Long venueId
    ) {
        PageResult<GovernanceAppealSummary> result =
                appealService.listAdminAppeals(page, pageSize, targetType, status, merchantId, venueId);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 平台管理员查询单条治理申诉详情（GET /api/admin/appeals/{appealId}）。
     */
    @GetMapping("/{appealId}")
    public ResponseEntity<ApiResult<GovernanceAppealSummary>> getAppeal(
            @PathVariable Long appealId
    ) {
        GovernanceAppealSummary result = appealService.getAdminAppeal(appealId);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 平台管理员审核治理申诉（POST /api/admin/appeals/{appealId}/review）。
     */
    @PostMapping("/{appealId}/review")
    public ResponseEntity<ApiResult<GovernanceAppealSummary>> reviewAppeal(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long appealId,
            @Valid @RequestBody GovernanceAppealReviewRequest request
    ) {
        GovernanceAppealSummary result = appealService.reviewAppeal(admin, appealId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
