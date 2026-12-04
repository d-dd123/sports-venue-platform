package com.sportsvenue.user.account.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 内部批量查询用户昵称请求模型。
 */
public record UserNicknameBatchRequest(
        @NotEmpty(message = "userIds 不能为空")
        @Size(max = 100, message = "单次最多查询 100 个用户")
        List<@NotNull(message = "userId 不能为空") @Positive(message = "userId 必须为正整数") Long> userIds
) {
}
