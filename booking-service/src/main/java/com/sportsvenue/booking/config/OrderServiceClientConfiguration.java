package com.sportsvenue.booking.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 配置调用 order-service 内部接口的同步 RestClient。
 */
@Configuration
@EnableConfigurationProperties(OrderServiceClientProperties.class)
public class OrderServiceClientConfiguration {

    @Bean
    public RestClient orderServiceRestClient(
            RestClient.Builder builder,
            OrderServiceClientProperties properties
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
