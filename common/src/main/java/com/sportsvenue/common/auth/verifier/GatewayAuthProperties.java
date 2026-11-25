package com.sportsvenue.common.auth.verifier;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 网关与下游业务服务之间的共享来源密钥配置属性。
 * 密钥仅从本机未提交配置读取，不得提交至仓库或输出到日志；因此本类不生成 toString 方法。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "security.gateway")
public class GatewayAuthProperties {

    @NotBlank
    private String gatewayKey;
}
