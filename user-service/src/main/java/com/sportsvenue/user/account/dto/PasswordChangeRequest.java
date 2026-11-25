package com.sportsvenue.user.account.dto;

import com.sportsvenue.user.shared.validation.Utf8ByteLength;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.validator.constraints.CodePointLength;

/**
 * 修改当前用户登录密码请求模型，对应 OpenAPI 的 PasswordChangeRequest。
 * 包含明文当前密码与新密码，因此不生成 toString 方法以避免凭据进入日志。
 */
@Getter
@Setter
@NoArgsConstructor
public class PasswordChangeRequest {

    @NotNull(message = "当前密码不能为空")
    @CodePointLength(min = 8, message = "当前密码至少需要 8 个字符")
    @Utf8ByteLength(max = 72, message = "当前密码不能超过 72 个 UTF-8 字节")
    private String currentPassword;

    @NotNull(message = "新密码不能为空")
    @CodePointLength(min = 8, message = "新密码至少需要 8 个字符")
    @Utf8ByteLength(max = 72, message = "新密码不能超过 72 个 UTF-8 字节")
    private String newPassword;
}
