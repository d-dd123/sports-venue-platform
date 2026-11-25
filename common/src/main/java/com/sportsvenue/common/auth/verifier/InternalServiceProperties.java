package com.sportsvenue.common.auth.verifier;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 服务间内部接口共享密钥配置属性。
 * 密钥仅从本机未提交配置读取，不得提交至代码仓库或输出到日志，故不生成 toString 方法。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "security.internal")
public class InternalServiceProperties {

    @NotBlank
    private String serviceKey;
}
