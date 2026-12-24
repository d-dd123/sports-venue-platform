package com.sportsvenue.venue.venue.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.venue.dto.VenueStatusUpdateRequest;
import com.sportsvenue.venue.venue.dto.VenueSummary;
import com.sportsvenue.venue.venue.dto.VenueUpsertRequest;
import com.sportsvenue.venue.venue.service.VenueService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商家场馆管理控制器。
 */
@Validated
@RestController
@RequestMapping("/api/venues")
public class VenueController {

    private final VenueService venueService;

    public VenueController(VenueService venueService) {
        this.venueService = venueService;
    }

    /**
     * 商家新增场馆（POST /api/venues）。
     */
    @PostMapping
    public ResponseEntity<ApiResult<VenueSummary>> createVenue(
            @CurrentUser AuthenticatedUser currentUser,
            @Valid @RequestBody VenueUpsertRequest request
    ) {
        VenueSummary result = venueService.createVenue(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResult.success(result));
    }

    /**
     * 查询当前商家名下场馆分页列表（GET /api/venues/mine）。
     */
    @GetMapping("/mine")
    public ResponseEntity<ApiResult<PageResult<VenueSummary>>> listMyVenues(
            @CurrentUser AuthenticatedUser currentUser,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize
    ) {
        PageResult<VenueSummary> result = venueService.listMyVenues(currentUser, page, pageSize);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 商家编辑场馆基础信息（PUT /api/venues/{venueId}）。
     */
    @PutMapping("/{venueId}")
    public ResponseEntity<ApiResult<VenueSummary>> updateVenue(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @Valid @RequestBody VenueUpsertRequest request
    ) {
        VenueSummary result = venueService.updateVenue(currentUser, venueId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 商家切换场馆运营状态（PATCH /api/venues/{venueId}/status）。
     */
    @PatchMapping("/{venueId}/status")
    public ResponseEntity<ApiResult<VenueSummary>> updateVenueStatus(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @Valid @RequestBody VenueStatusUpdateRequest request
    ) {
        VenueSummary result = venueService.updateVenueStatus(currentUser, venueId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
