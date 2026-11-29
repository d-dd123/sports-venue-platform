package com.sportsvenue.venue.pricing.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.venue.pricing.dto.PriceRuleItem;
import com.sportsvenue.venue.pricing.dto.PriceRuleUpsertRequest;
import com.sportsvenue.venue.pricing.service.PriceRuleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 场馆分时价格规则管理控制器。
 */
@Validated
@RestController
@RequestMapping("/api/venues/{venueId}/price-rules")
public class PriceRuleController {

    private final PriceRuleService priceRuleService;

    public PriceRuleController(PriceRuleService priceRuleService) {
        this.priceRuleService = priceRuleService;
    }

    /**
     * 查询场馆全部价格规则（GET /api/venues/{venueId}/price-rules）。
     */
    @GetMapping
    public ResponseEntity<ApiResult<List<PriceRuleItem>>> listVenuePriceRules(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @RequestParam(required = false) String priceScope,
            @RequestParam(required = false) String calendarScope
    ) {
        List<PriceRuleItem> rules = priceRuleService.listVenuePriceRules(
                currentUser, venueId, priceScope, calendarScope);
        return ResponseEntity.ok(ApiResult.success(rules));
    }

    /**
     * 新增项目默认价或场地专属价格规则（POST /api/venues/{venueId}/price-rules）。
     */
    @PostMapping
    public ResponseEntity<ApiResult<PriceRuleItem>> createPriceRule(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @Valid @RequestBody PriceRuleUpsertRequest request
    ) {
        PriceRuleItem rule = priceRuleService.createPriceRule(currentUser, venueId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResult.success(rule));
    }

    /**
     * 修改价格规则（PUT /api/venues/{venueId}/price-rules/{priceRuleId}）。
     */
    @PutMapping("/{priceRuleId}")
    public ResponseEntity<ApiResult<PriceRuleItem>> updatePriceRule(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @PathVariable Long priceRuleId,
            @Valid @RequestBody PriceRuleUpsertRequest request
    ) {
        PriceRuleItem rule = priceRuleService.updatePriceRule(currentUser, venueId, priceRuleId, request);
        return ResponseEntity.ok(ApiResult.success(rule));
    }

    /**
     * 删除价格规则（DELETE /api/venues/{venueId}/price-rules/{priceRuleId}）。
     */
    @DeleteMapping("/{priceRuleId}")
    public ResponseEntity<Void> deletePriceRule(
            @CurrentUser AuthenticatedUser currentUser,
            @PathVariable Long venueId,
            @PathVariable Long priceRuleId
    ) {
        priceRuleService.deletePriceRule(currentUser, venueId, priceRuleId);
        return ResponseEntity.noContent().build();
    }
}
