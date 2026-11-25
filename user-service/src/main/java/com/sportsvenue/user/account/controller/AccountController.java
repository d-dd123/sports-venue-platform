package com.sportsvenue.user.account.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.user.account.dto.NicknameUpdateRequest;
import com.sportsvenue.user.account.dto.PasswordChangeRequest;
import com.sportsvenue.user.account.dto.PhoneChangeRequest;
import com.sportsvenue.user.account.dto.UserProfile;
import com.sportsvenue.user.account.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前登录用户账号资料控制器；接口访问权限由 Spring Security Filter Chain 统一保护。
 */
@RestController
@RequestMapping("/api/users")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    /**
     * 查看当前已认证用户资料（GET /api/users/me）。
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResult<UserProfile>> getCurrentUser(
            @CurrentUser AuthenticatedUser currentUser
    ) {
        UserProfile profile = accountService.getCurrentUser(currentUser);
        return ResponseEntity.ok(ApiResult.success(profile));
    }

    /**
     * 修改当前已认证用户昵称（PATCH /api/users/me/nickname）。
     */
    @PatchMapping("/me/nickname")
    public ResponseEntity<ApiResult<UserProfile>> updateCurrentNickname(
            @CurrentUser AuthenticatedUser currentUser,
            @Valid @RequestBody NicknameUpdateRequest request
    ) {
        UserProfile profile = accountService.updateCurrentNickname(currentUser, request);
        return ResponseEntity.ok(ApiResult.success(profile));
    }

    /**
     * 验证当前密码后更换当前已认证用户登录手机号（PATCH /api/users/me/phone）。
     */
    @PatchMapping("/me/phone")
    public ResponseEntity<ApiResult<UserProfile>> changeCurrentPhone(
            @CurrentUser AuthenticatedUser currentUser,
            @Valid @RequestBody PhoneChangeRequest request
    ) {
        UserProfile profile = accountService.changeCurrentPhone(currentUser, request);
        return ResponseEntity.ok(ApiResult.success(profile));
    }

    /**
     * 验证当前密码后修改当前已认证用户登录密码（PATCH /api/users/me/password）。
     */
    @PatchMapping("/me/password")
    public ResponseEntity<Void> changeCurrentPassword(
            @CurrentUser AuthenticatedUser currentUser,
            @Valid @RequestBody PasswordChangeRequest request
    ) {
        accountService.changeCurrentPassword(currentUser, request);
        return ResponseEntity.noContent().build();
    }
}
