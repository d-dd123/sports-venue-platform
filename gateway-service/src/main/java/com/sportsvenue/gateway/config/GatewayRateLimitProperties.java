package com.sportsvenue.gateway.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 网关分级令牌桶限流配置：分别保护高开销认证接口（按 IP）与核心交易写接口（按登录用户）。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "gateway.rate-limit")
public class GatewayRateLimitProperties {

    private boolean enabled = true;

    @Valid
    @NotNull
    private BucketPolicy auth = new BucketPolicy(20, 40);

    @Valid
    @NotNull
    private BucketPolicy trade = new BucketPolicy(15, 30);

    @Getter
    @Setter
    public static class BucketPolicy {

        @Min(1)
        private int replenishRate;

        @Min(1)
        private int burstCapacity;

        public BucketPolicy() {
        }

        public BucketPolicy(int replenishRate, int burstCapacity) {
            this.replenishRate = replenishRate;
            this.burstCapacity = burstCapacity;
        }
    }
}
