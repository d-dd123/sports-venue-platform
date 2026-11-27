package com.sportsvenue.venue.merchant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 商家入驻申请/修改重申请求模型，对应 OpenAPI 的 MerchantApplicationRequest。
 */
public record MerchantApplicationRequest(
        @NotBlank(message = "经营主体名称不能为空")
        @Size(max = 160, message = "经营主体名称长度不能超过 160 个字符")
        String businessName,

        @NotBlank(message = "联系人姓名不能为空")
        @Size(max = 80, message = "联系人姓名长度不能超过 80 个字符")
        String contactName,

        @NotBlank(message = "联系手机号不能为空")
        @Pattern(regexp = "^[0-9]{11}$", message = "联系手机号必须是 11 位中国大陆数字")
        String contactPhone
) {
}
