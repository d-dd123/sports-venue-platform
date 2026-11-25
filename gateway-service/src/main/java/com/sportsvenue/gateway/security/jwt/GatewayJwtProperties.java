package com.sportsvenue.gateway.security.jwt;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 网关 JWT 验签配置属性。
 * 签名密钥仅从本机未提交配置（application-local.yaml）读取，不得提交仓库或输出日志，故不生成 toString。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "security.jwt")
public class GatewayJwtProperties {

    @NotBlank
    private String issuer;

    @NotBlank
    private String audience;

    @NotBlank
    private String secretBase64;
}
