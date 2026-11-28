package com.sportsvenue.venue.schedule.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.venue.schedule.dto.ScheduleRuleItem;
import com.sportsvenue.venue.schedule.dto.SpecialDateRuleItem;
import com.sportsvenue.venue.schedule.dto.SpecialDateUpsertRequest;
import com.sportsvenue.venue.schedule.dto.WeeklySchedulePutRequest;
import com.sportsvenue.venue.schedule.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 场馆常规营业排期与特殊日期规则控制器。
 */
@Validated
@RestController
@RequestMapping("/api/venues/{venueId}")
public class VenueScheduleController {

    private final ScheduleService scheduleService;

    public VenueScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    /**
     * 查询场馆常规星期营业排期（GET /api/venues/{venueId}/schedules）。
     */
    @GetMapping("/schedules")
    public ResponseEntity<ApiResult<List<ScheduleRuleItem>>> listVenueSchedules(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId
    ) {
        List<ScheduleRuleItem> rules = scheduleService.listVenueSchedules(currentUser, venueId);
        return ResponseEntity.ok(ApiResult.success(rules));
    }

    /**
     * 整周覆盖保存场馆常规营业排期（PUT /api/venues/{venueId}/schedules）。
     */
    @PutMapping("/schedules")
    public ResponseEntity<ApiResult<List<ScheduleRuleItem>>> replaceVenueSchedules(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @Valid @RequestBody WeeklySchedulePutRequest request
    ) {
        List<ScheduleRuleItem> rules = scheduleService.replaceVenueSchedules(currentUser, venueId, request);
        return ResponseEntity.ok(ApiResult.success(rules));
    }

    /**
     * 查询场馆特殊日期营业规则列表（GET /api/venues/{venueId}/special-dates）。
     */
    @GetMapping("/special-dates")
    public ResponseEntity<ApiResult<List<SpecialDateRuleItem>>> listVenueSpecialDates(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        List<SpecialDateRuleItem> rules = scheduleService.listVenueSpecialDates(
                currentUser, venueId, fromDate, toDate);
        return ResponseEntity.ok(ApiResult.success(rules));
    }

    /**
     * 设置或覆盖指定日期的特殊营业/闭馆规则（PUT /api/venues/{venueId}/special-dates/{businessDate}）。
     */
    @PutMapping("/special-dates/{businessDate}")
    public ResponseEntity<ApiResult<SpecialDateRuleItem>> upsertSpecialDateRule(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
            @Valid @RequestBody SpecialDateUpsertRequest request
    ) {
        SpecialDateRuleItem rule = scheduleService.upsertSpecialDateRule(
                currentUser, venueId, businessDate, request);
        return ResponseEntity.ok(ApiResult.success(rule));
    }

    /**
     * 删除指定日期的特殊营业规则（DELETE /api/venues/{venueId}/special-dates/{businessDate}）。
     */
    @DeleteMapping("/special-dates/{businessDate}")
    public ResponseEntity<Void> deleteSpecialDateRule(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate
    ) {
        scheduleService.deleteSpecialDateRule(currentUser, venueId, businessDate);
        return ResponseEntity.noContent().build();
    }
}
