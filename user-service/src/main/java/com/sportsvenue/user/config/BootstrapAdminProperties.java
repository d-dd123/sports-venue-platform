package com.sportsvenue.user.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 首个平台管理员受控初始化配置属性。
 * 手机号与密码仅从本机未提交配置读取，不得提交仓库或写入日志，故不生成 toString 方法。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "bootstrap.admin")
public class BootstrapAdminProperties {

    private boolean enabled = false;
    private String phone;
    private String password;
    private String nickname = "平台管理员";
}
