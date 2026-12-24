package com.sportsvenue.venue.appeal.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealCreateRequest;
import com.sportsvenue.venue.appeal.dto.GovernanceAppealSummary;
import com.sportsvenue.venue.appeal.service.GovernanceAppealService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商家端治理申诉控制器。
 */
@Validated
@RestController
@RequestMapping("/api/merchants/appeals")
public class MerchantAppealController {

    private final GovernanceAppealService appealService;

    public MerchantAppealController(GovernanceAppealService appealService) {
        this.appealService = appealService;
    }

    /**
     * 商家提交停用恢复申诉或场馆强下架整改申诉（POST /api/merchants/appeals）。
     */
    @PostMapping
    public ResponseEntity<ApiResult<GovernanceAppealSummary>> submitAppeal(
            @CurrentUser AuthenticatedUser currentUser,
            @Valid @RequestBody GovernanceAppealCreateRequest request
    ) {
        GovernanceAppealSummary result = appealService.submitAppeal(currentUser, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 商家分页查询本商家申诉历史（GET /api/merchants/appeals/me）。
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResult<PageResult<GovernanceAppealSummary>>> listMyAppeals(
            @CurrentUser AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String status
    ) {
        PageResult<GovernanceAppealSummary> result =
                appealService.listMyAppeals(currentUser, page, pageSize, targetType, status);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
