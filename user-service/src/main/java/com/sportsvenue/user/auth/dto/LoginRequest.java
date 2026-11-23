package com.sportsvenue.user.auth.dto;

import com.sportsvenue.user.shared.validation.Utf8ByteLength;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.validator.constraints.CodePointLength;

/**
 * 手机号密码登录请求体；不生成 toString，避免明文密码被误写入日志。
 */
@Getter
@Setter
@NoArgsConstructor
public class LoginRequest {

    @NotNull(message = "手机号不能为空")
    @Pattern(regexp = "^[0-9]{11}$",
            message = "手机号必须是 11 位 ASCII 数字")
    private String phone;

    @NotNull(message = "密码不能为空")
    @CodePointLength(min = 8, message = "密码至少需要 8 个字符")
    @Utf8ByteLength(max = 72, message = "密码不能超过 72 个 UTF-8 字节")
    private String password;
}
