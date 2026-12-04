package com.sportsvenue.user.account.controller;

import com.sportsvenue.common.response.ApiResult;
import com.sportsvenue.user.account.dto.UserNicknameBatchRequest;
import com.sportsvenue.user.account.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务间内部用户资料查询控制器（受 X-Service-Key 安全过滤链保护）。
 */
@RestController
@RequestMapping("/internal/users")
public class InternalAccountController {

    private final AccountService accountService;

    public InternalAccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    /**
     * 批量查询用户昵称映射（POST /internal/users/nicknames）。
     */
    @PostMapping("/nicknames")
    public ResponseEntity<ApiResult<Map<String, String>>> getNicknames(
            @Valid @RequestBody UserNicknameBatchRequest request
    ) {
        return ResponseEntity.ok(ApiResult.success(accountService.getNicknamesByIds(request.userIds())));
    }
}
