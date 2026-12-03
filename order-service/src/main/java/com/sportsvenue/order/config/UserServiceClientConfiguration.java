package com.sportsvenue.order.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 配置调用 user-service 内部接口的同步 RestClient，显式设置连接与读取超时时间。
 */
@Configuration
@EnableConfigurationProperties(UserServiceClientProperties.class)
public class UserServiceClientConfiguration {

    @Bean
    public RestClient userServiceRestClient(
            RestClient.Builder builder,
            UserServiceClientProperties properties
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        int timeoutMs = (int) Math.min(Integer.MAX_VALUE, properties.getTimeout().toMillis());
        requestFactory.setConnectTimeout(timeoutMs);
        requestFactory.setReadTimeout(timeoutMs);

        return builder
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
