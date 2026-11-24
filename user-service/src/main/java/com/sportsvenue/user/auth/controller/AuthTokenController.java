package com.sportsvenue.user.auth.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.user.auth.dto.RefreshRequest;
import com.sportsvenue.user.auth.service.AuthSessionService;
import com.sportsvenue.user.security.dto.TokenPair;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 令牌刷新接口控制器：提供基于 Refresh Token 的单次轮换刷新入口。
 */
@RestController
@RequestMapping("/api/auth/tokens")
public class AuthTokenController {

    private final AuthSessionService authSessionService;

    public AuthTokenController(AuthSessionService authSessionService) {
        this.authSessionService = authSessionService;
    }

    /**
     * 使用有效 Refresh Token 轮换新令牌对（POST /api/auth/tokens/refresh）。
     */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResult<TokenPair>> refresh(
            @Valid @RequestBody RefreshRequest request
    ) {
        TokenPair tokenPair = authSessionService.refresh(request);
        return ResponseEntity.ok(ApiResult.success(tokenPair));
    }
}
