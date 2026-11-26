package com.sportsvenue.user.auth.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.user.auth.dto.UserAuthorizationState;
import com.sportsvenue.user.auth.service.InternalAuthorizationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务间内部授权查询控制器（受 X-Service-Key 安全过滤链保护）。
 */
@RestController
@RequestMapping("/internal/users")
public class InternalAuthorizationController {

    private final InternalAuthorizationService internalAuthorizationService;

    public InternalAuthorizationController(
            InternalAuthorizationService internalAuthorizationService
    ) {
        this.internalAuthorizationService = internalAuthorizationService;
    }

    /**
     * 查询用户权威账号状态、全局角色与 token_version（GET /internal/users/{userId}/authorization）。
     */
    @GetMapping("/{userId}/authorization")
    public ResponseEntity<ApiResult<UserAuthorizationState>> getAuthorizationState(
            @PathVariable Long userId
    ) {
        UserAuthorizationState state = internalAuthorizationService.getAuthorizationState(userId);
        return ResponseEntity.ok(ApiResult.success(state));
    }
}
