package com.sportsvenue.user.account.dto;

import com.sportsvenue.user.shared.validation.Utf8ByteLength;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.validator.constraints.CodePointLength;

/**
 * 更换当前用户登录手机号请求模型，对应 OpenAPI 的 PhoneChangeRequest。
 * 包含明文当前密码，因此不生成 toString 方法以避免凭据进入日志。
 */
@Getter
@Setter
@NoArgsConstructor
public class PhoneChangeRequest {

    @NotNull(message = "当前密码不能为空")
    @CodePointLength(min = 8, message = "当前密码至少需要 8 个字符")
    @Utf8ByteLength(max = 72, message = "当前密码不能超过 72 个 UTF-8 字节")
    private String currentPassword;

    @NotNull(message = "新手机号不能为空")
    @Pattern(regexp = "^[0-9]{11}$",
            message = "手机号必须是 11 位 ASCII 数字")
    private String newPhone;
}
