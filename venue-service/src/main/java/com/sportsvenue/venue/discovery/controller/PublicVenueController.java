package com.sportsvenue.venue.discovery.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.venue.discovery.dto.PublicVenueDetail;
import com.sportsvenue.venue.discovery.service.PublicVenueService;
import com.sportsvenue.venue.venue.dto.VenueSummary;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 场馆发现控制器（面向已登录用户提供可浏览场馆列表与详情）。
 */
@Validated
@RestController
@RequestMapping("/api/venues")
public class PublicVenueController {

    private final PublicVenueService publicVenueService;

    public PublicVenueController(PublicVenueService publicVenueService) {
        this.publicVenueService = publicVenueService;
    }

    /**
     * 查询已审核且已上架的场馆分页列表（GET /api/venues）。
     */
    @GetMapping
    public ResponseEntity<ApiResult<PageResult<VenueSummary>>> listPublicVenues(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize,
            @RequestParam(required = false) String sportType,
            @RequestParam(required = false) @Size(max = 64, message = "city 长度不能超过 64") String city,
            @RequestParam(required = false) @Size(max = 64, message = "district 长度不能超过 64") String district,
            @RequestParam(required = false) @Size(max = 120, message = "keyword 长度不能超过 120") String keyword
    ) {
        PageResult<VenueSummary> result = publicVenueService.listPublicVenues(
                page, pageSize, sportType, city, district, keyword
        );
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 查询单个可见场馆详情（GET /api/venues/{venueId}）。
     */
    @GetMapping("/{venueId}")
    public ResponseEntity<ApiResult<PublicVenueDetail>> getPublicVenueDetail(
            @PathVariable Long venueId
    ) {
        PublicVenueDetail detail = publicVenueService.getPublicVenueDetail(venueId);
        return ResponseEntity.ok(ApiResult.success(detail));
    }
}
