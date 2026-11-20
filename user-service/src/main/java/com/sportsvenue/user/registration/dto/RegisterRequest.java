package com.sportsvenue.user.registration.dto;

import com.sportsvenue.user.registration.validation.Utf8ByteLength;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.validator.constraints.CodePointLength;

@Getter
@Setter
@NoArgsConstructor
public class RegisterRequest {

    @NotNull(message = "手机号不能为空")
    @Pattern(regexp = "^[0-9]{11}$",
            message = "手机号必须是 11 位 ASCII 数字")
    private String phone;

    @NotNull(message = "密码不能为空")
    @CodePointLength(min = 8, message = "密码至少需要 8 个字符")
    @Utf8ByteLength(max = 72, message = "密码不能超过 72 个 UTF-8 字节")
    private String password;

    @CodePointLength(min = 2, max = 32,
            message = "昵称长度必须为 2 至 32 个字符")
    @Pattern(regexp = "^[\\p{L}\\p{N}_-]+$",
            message = "昵称只能包含 Unicode 字母、数字、下划线或连字符")
    private String nickname;
}
