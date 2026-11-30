package com.sportsvenue.booking.availability.controller;

import com.sportsvenue.booking.availability.dto.VenueAvailabilityResponse;
import com.sportsvenue.booking.availability.service.AvailabilityService;
import com.sportsvenue.common.response.ApiResult;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 场馆可预约时间片实时查询控制器（登录用户通过网关鉴权后调用）。
 */
@Validated
@RestController
@RequestMapping("/api/venues")
public class AvailabilityController {

    private final AvailabilityService availabilityService;

    public AvailabilityController(AvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    /**
     * 查询场馆指定营业日各启用场地的 60 分钟时间片价格与实时占用状态（GET /api/venues/{venueId}/availability）。
     */
    @GetMapping("/{venueId}/availability")
    public ResponseEntity<ApiResult<VenueAvailabilityResponse>> getVenueAvailability(
            @PathVariable Long venueId,
            @RequestParam @NotNull(message = "businessDate 不能为空") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
            @RequestParam(required = false) String sportType
    ) {
        VenueAvailabilityResponse response =
                availabilityService.getVenueAvailability(venueId, businessDate, sportType);
        return ResponseEntity.ok(ApiResult.success(response));
    }
}
