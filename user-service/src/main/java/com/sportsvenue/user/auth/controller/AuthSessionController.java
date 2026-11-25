package com.sportsvenue.user.auth.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.user.auth.dto.AuthResult;
import com.sportsvenue.user.auth.dto.LoginRequest;
import com.sportsvenue.user.auth.service.AuthSessionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证会话接口控制器：提供登录与退出当前会话入口。
 */
@RestController
@RequestMapping("/api/auth/sessions")
public class AuthSessionController {

    private final AuthSessionService authSessionService;

    public AuthSessionController(AuthSessionService authSessionService) {
        this.authSessionService = authSessionService;
    }

    /**
     * 使用手机号和密码登录，创建新的会话并返回访问令牌与刷新令牌。
     */
    @PostMapping
    public ResponseEntity<ApiResult<AuthResult>> login(
            @Valid @RequestBody LoginRequest request
    ) {
        AuthResult result = authSessionService.login(request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 退出当前登录会话（DELETE /api/auth/sessions/current）。
     * 成功后返回 HTTP 204 No Content，不返回响应体。
     */
    @DeleteMapping("/current")
    public ResponseEntity<Void> logout(
            @CurrentUser AuthenticatedUser currentUser
    ) {
        authSessionService.logout(currentUser);
        return ResponseEntity.noContent().build();
    }
}
