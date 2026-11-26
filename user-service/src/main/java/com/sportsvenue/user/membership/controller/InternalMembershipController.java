package com.sportsvenue.user.membership.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.user.membership.dto.ActivateMerchantMembershipRequest;
import com.sportsvenue.user.membership.dto.MerchantMembership;
import com.sportsvenue.user.membership.service.MembershipService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商家成员关系内部接口控制器（受 X-Service-Key 安全过滤链保护）。
 */
@RestController
@RequestMapping("/internal")
public class InternalMembershipController {

    private final MembershipService membershipService;

    public InternalMembershipController(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    /**
     * 查询用户当前生效的商家成员关系（GET /internal/users/{userId}/merchant-membership）。
     */
    @GetMapping("/users/{userId}/merchant-membership")
    public ResponseEntity<ApiResult<MerchantMembership>> getUserMerchantMembership(
            @PathVariable Long userId
    ) {
        MerchantMembership membership = membershipService.getUserMerchantMembership(userId);
        return ResponseEntity.ok(ApiResult.success(membership));
    }

    /**
     * 商家入驻审核通过后绑定成员关系并授予 MERCHANT 角色（POST /internal/merchant-memberships）。
     */
    @PostMapping("/merchant-memberships")
    public ResponseEntity<ApiResult<MerchantMembership>> activateMerchantMembership(
            @Valid @RequestBody ActivateMerchantMembershipRequest request
    ) {
        MerchantMembership membership = membershipService.activateMerchantMembership(request);
        return ResponseEntity.ok(ApiResult.success(membership));
    }
}
