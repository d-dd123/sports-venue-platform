package com.sportsvenue.venue.court.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.venue.court.dto.CourtCreateRequest;
import com.sportsvenue.venue.court.dto.CourtStatusUpdateRequest;
import com.sportsvenue.venue.court.dto.CourtSummary;
import com.sportsvenue.venue.court.dto.CourtUpdateRequest;
import com.sportsvenue.venue.court.service.CourtService;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 场馆内场地管理控制器。
 */
@Validated
@RestController
@RequestMapping("/api/venues/{venueId}/courts")
public class CourtController {

    private final CourtService courtService;

    public CourtController(CourtService courtService) {
        this.courtService = courtService;
    }

    /**
     * 查询场馆下的全部场地（GET /api/venues/{venueId}/courts）。
     */
    @GetMapping
    public ResponseEntity<ApiResult<List<CourtSummary>>> listVenueCourts(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId
    ) {
        List<CourtSummary> courts = courtService.listVenueCourts(currentUser, venueId);
        return ResponseEntity.ok(ApiResult.success(courts));
    }

    /**
     * 为场馆新增场地（POST /api/venues/{venueId}/courts，自动递增编号）。
     */
    @PostMapping
    public ResponseEntity<ApiResult<CourtSummary>> createCourt(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @Valid @RequestBody CourtCreateRequest request
    ) {
        CourtSummary court = courtService.createCourt(currentUser, venueId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResult.success(court));
    }

    /**
     * 修改场地信息（PUT /api/venues/{venueId}/courts/{courtId}）。
     */
    @PutMapping("/{courtId}")
    public ResponseEntity<ApiResult<CourtSummary>> updateCourt(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @PathVariable Long courtId,
            @Valid @RequestBody CourtUpdateRequest request
    ) {
        CourtSummary court = courtService.updateCourt(currentUser, venueId, courtId, request);
        return ResponseEntity.ok(ApiResult.success(court));
    }

    /**
     * 启用或停用场地（PATCH /api/venues/{venueId}/courts/{courtId}/status）。
     */
    @PatchMapping("/{courtId}/status")
    public ResponseEntity<ApiResult<CourtSummary>> updateCourtStatus(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @PathVariable Long courtId,
            @Valid @RequestBody CourtStatusUpdateRequest request
    ) {
        CourtSummary court = courtService.updateCourtStatus(currentUser, venueId, courtId, request);
        return ResponseEntity.ok(ApiResult.success(court));
    }
}
