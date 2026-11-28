package com.sportsvenue.venue.venue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增或编辑场馆请求体，对应 OpenAPI 的 VenueUpsertRequest。
 */
public record VenueUpsertRequest(
        @NotBlank(message = "场馆名称不能为空")
        @Size(max = 160, message = "场馆名称长度不能超过 160 个字符")
        String venueName,

        @NotEmpty(message = "至少选择一种运动类型")
        List<@NotBlank(message = "运动类型不能为空") String> sportTypes,

        @Size(max = 1000, message = "场馆简介长度不能超过 1000 个字符")
        String description,

        @NotBlank(message = "联系电话不能为空")
        @Pattern(regexp = "^[0-9-]{7,20}$", message = "联系电话仅允许 7 到 20 位数字或短横线")
        String contactPhone,

        @NotBlank(message = "所在省份不能为空")
        @Size(max = 64, message = "省份长度不能超过 64 个字符")
        String province,

        @NotBlank(message = "所在城市不能为空")
        @Size(max = 64, message = "城市长度不能超过 64 个字符")
        String city,

        @Size(max = 64, message = "区县长度不能超过 64 个字符")
        String district,

        @NotBlank(message = "详细地址不能为空")
        @Size(max = 320, message = "详细地址长度不能超过 320 个字符")
        String address,

        @Size(max = 64, message = "时区标识长度不能超过 64 个字符")
        String zoneId
) {
}
