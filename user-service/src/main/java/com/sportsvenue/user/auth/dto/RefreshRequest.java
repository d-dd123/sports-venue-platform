package com.sportsvenue.user.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 刷新令牌请求体；不生成 toString，避免敏感刷新凭据被写入日志。
 */
@Getter
@Setter
@NoArgsConstructor
public class RefreshRequest {

    @NotBlank(message = "刷新令牌不能为空")
    @Size(min = 32, max = 512, message = "刷新令牌格式无效")
    private String refreshToken;
}
