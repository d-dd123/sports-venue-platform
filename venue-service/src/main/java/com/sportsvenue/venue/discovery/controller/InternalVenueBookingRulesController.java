package com.sportsvenue.venue.discovery.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.venue.discovery.dto.VenueBookingRulesSnapshot;
import com.sportsvenue.venue.discovery.service.PublicVenueService;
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
 * 服务间内部预约规则查询控制器（由 common.auth 拦截 /internal/** 要求 X-Service-Key）。
 */
@Validated
@RestController
@RequestMapping("/internal/venues")
public class InternalVenueBookingRulesController {

    private final PublicVenueService publicVenueService;

    public InternalVenueBookingRulesController(PublicVenueService publicVenueService) {
        this.publicVenueService = publicVenueService;
    }

    /**
     * 获取场馆指定营业日有效的状态、时区、排期、启用场地及候选价格规则（GET /internal/venues/{venueId}/booking-rules）。
     */
    @GetMapping("/{venueId}/booking-rules")
    public ResponseEntity<ApiResult<VenueBookingRulesSnapshot>> getVenueBookingRules(
            @PathVariable Long venueId,
            @RequestParam @NotNull(message = "businessDate 不能为空") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate
    ) {
        VenueBookingRulesSnapshot snapshot = publicVenueService.getVenueBookingRules(venueId, businessDate);
        return ResponseEntity.ok(ApiResult.success(snapshot));
    }
}
