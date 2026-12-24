package com.sportsvenue.user.admin.controller;

import com.sportsvenue.common.auth.context.AuthenticatedUser;
import com.sportsvenue.common.auth.context.CurrentUser;
import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.common.response.PageResult;
import com.sportsvenue.user.account.dto.NicknameUpdateRequest;
import com.sportsvenue.user.admin.dto.AccountStatusUpdateRequest;
import com.sportsvenue.user.admin.dto.PlatformAdminRoleUpdateRequest;
import com.sportsvenue.user.admin.dto.UserAdmin;
import com.sportsvenue.user.admin.service.AdminUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台管理员用户管理控制器（由 common.auth 自动拦截 /api/admin/** 要求 PLATFORM_ADMIN）。
 */
@Validated
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    /**
     * 分页查询用户列表（GET /api/admin/users）。
     */
    @GetMapping
    public ResponseEntity<ApiResult<PageResult<UserAdmin>>> listUsers(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "page 不能小于 1") @Max(value = 1000, message = "page 不能超过 1000") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "pageSize 不能小于 1") @Max(value = 100, message = "pageSize 不能超过 100") int pageSize,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) @Size(max = 32, message = "nickname 长度不能超过 32") String nickname,
            @RequestParam(required = false) String accountStatus
    ) {
        PageResult<UserAdmin> result = adminUserService.listUsers(page, pageSize, phone, nickname, accountStatus);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 启用或停用账号（PATCH /api/admin/users/{userId}/status）。
     */
    @PatchMapping("/{userId}/status")
    public ResponseEntity<ApiResult<UserAdmin>> updateUserStatus(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long userId,
            @Valid @RequestBody AccountStatusUpdateRequest request
    ) {
        UserAdmin result = adminUserService.updateUserStatus(admin, userId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 修改账号昵称（PATCH /api/admin/users/{userId}/profile）。
     */
    @PatchMapping("/{userId}/profile")
    public ResponseEntity<ApiResult<UserAdmin>> updateUserProfileAsAdmin(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long userId,
            @Valid @RequestBody NicknameUpdateRequest request
    ) {
        UserAdmin result = adminUserService.updateUserProfileAsAdmin(admin, userId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }

    /**
     * 授予或撤销平台管理员角色（PUT /api/admin/users/{userId}/roles/platform-admin）。
     */
    @PutMapping("/{userId}/roles/platform-admin")
    public ResponseEntity<ApiResult<UserAdmin>> setPlatformAdminRole(
            @CurrentUser AuthenticatedUser admin,
            @PathVariable Long userId,
            @Valid @RequestBody PlatformAdminRoleUpdateRequest request
    ) {
        UserAdmin result = adminUserService.setPlatformAdminRole(admin, userId, request);
        return ResponseEntity.ok(ApiResult.success(result));
    }
}
