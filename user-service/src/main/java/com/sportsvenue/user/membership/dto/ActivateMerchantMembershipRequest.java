package com.sportsvenue.user.membership.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 商家审核通过后激活成员关系及 MERCHANT 角色请求模型，对应 OpenAPI 的 ActivateMerchantMembershipRequest。
 */
public record ActivateMerchantMembershipRequest(
        @NotBlank(message = "userId 不能为空")
        @Pattern(regexp = "^[1-9][0-9]*$", message = "userId 必须是正整数字符串")
        String userId,

        @NotBlank(message = "merchantId 不能为空")
        @Pattern(regexp = "^[1-9][0-9]*$", message = "merchantId 必须是正整数字符串")
        String merchantId,

        @NotBlank(message = "operatorUserId 不能为空")
        @Pattern(regexp = "^[1-9][0-9]*$", message = "operatorUserId 必须是正整数字符串")
        String operatorUserId
) {
}
