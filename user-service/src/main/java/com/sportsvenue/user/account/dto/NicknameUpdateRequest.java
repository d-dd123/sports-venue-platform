package com.sportsvenue.user.account.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.validator.constraints.CodePointLength;

/**
 * 修改当前用户昵称请求模型，对应 OpenAPI 的 NicknameUpdateRequest。
 */
@Getter
@Setter
@NoArgsConstructor
public class NicknameUpdateRequest {

    @NotNull(message = "昵称不能为空")
    @CodePointLength(min = 2, max = 32,
            message = "昵称长度必须为 2 至 32 个字符")
    @Pattern(regexp = "^[\\p{L}\\p{N}_-]+$",
            message = "昵称只能包含 Unicode 字母、数字、下划线或连字符")
    private String nickname;
}
