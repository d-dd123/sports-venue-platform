package com.sportsvenue.venue.venue.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.venue.dto.VenueForceOfflineRequest;
import com.sportsvenue.venue.venue.dto.VenueRestoreRequest;
import com.sportsvenue.venue.venue.dto.VenueReviewRequest;
import com.sportsvenue.venue.venue.dto.VenueSummary;
import com.sportsvenue.venue.venue.service.VenueService;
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
 * 平台管理员场馆审核与上下架管理控制器（由 common.auth 自动拦截 /api/admin/** 要求 PLATFORM_ADMIN）。
 */
@Validated
@RestController
@RequestMapping("/api/admin/venues")
public class AdminVenueController {

    private final VenueService venueService;

    public AdminVenueController(VenueService venueService) {
        this.venueService = venueService;
    }

    /**
     * 平台分页查询场馆列表（GET /api/admin/venues）。
     */
    @GetMapping
    public ResponseEntity<ApiResult<PageResult<VenueSummary>>> listAdminVenues(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(required = false) String reviewStatus,
            @RequestParam(required = false) String venueStatus
    ) {
        PageResult<VenueSummary> result = venueService.listAdminVenues(page, pageSize, merchantId, reviewStatus, venueStatus);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 平台审核场馆（POST /api/admin/venues/{venueId}/review）。
     */
    @PostMapping("/{venueId}/review")
    public ResponseEntity<ApiResult<VenueSummary>> reviewVenue(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long venueId,
            @Valid @RequestBody VenueReviewRequest request
    ) {
        VenueSummary result = venueService.reviewVenue(admin, venueId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 平台强制下架场馆（PATCH /api/admin/venues/{venueId}/offline）。
     */
    @PatchMapping("/{venueId}/offline")
    public ResponseEntity<ApiResult<VenueSummary>> forceOfflineVenue(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long venueId,
            @Valid @RequestBody VenueForceOfflineRequest request
    ) {
        VenueSummary result = venueService.forceOfflineVenue(admin, venueId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 平台恢复强制下架场馆（PATCH /api/admin/venues/{venueId}/restore）。
     */
    @PatchMapping("/{venueId}/restore")
    public ResponseEntity<ApiResult<VenueSummary>> restoreVenue(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long venueId,
            @Valid @RequestBody VenueRestoreRequest request
    ) {
        VenueSummary result = venueService.restoreVenue(admin, venueId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
