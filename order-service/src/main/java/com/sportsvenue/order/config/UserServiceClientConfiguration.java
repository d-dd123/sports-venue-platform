package com.sportsvenue.order.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 配置调用 user-service 内部接口的同步 RestClient：
 * 1) {@code userServiceRestClient} 用于核心商家成员鉴权查询（连接超时 2s + 读超时 5s）；
 * 2) {@code userProfileRestClient} 专用于非核心展示昵称批量补全（连接超时 1s + 读超时 1.5s），避免慢调用拖垮主业务。
 */
@Configuration
@EnableConfigurationProperties(UserServiceClientProperties.class)
public class UserServiceClientConfiguration {

    private static final Duration MAX_CORE_CONNECT_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    @Primary
    public RestClient userServiceRestClient(
            RestClient.Builder builder,
            UserServiceClientProperties properties
    ) {
        Duration readTimeout = properties.getTimeout();
        Duration connectTimeout = readTimeout.compareTo(MAX_CORE_CONNECT_TIMEOUT) < 0
                ? readTimeout
                : MAX_CORE_CONNECT_TIMEOUT;
        return buildRestClient(builder, properties.getBaseUrl(), connectTimeout, readTimeout);
    }

    @Bean
    public RestClient userProfileRestClient(
            RestClient.Builder builder,
            UserServiceClientProperties properties
    ) {
        return buildRestClient(
                builder,
                properties.getBaseUrl(),
                properties.getProfileConnectTimeout(),
                properties.getProfileReadTimeout()
        );
    }

    private RestClient buildRestClient(
            RestClient.Builder builder,
            String baseUrl,
            Duration connectTimeout,
            Duration readTimeout
    ) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);

        return builder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }
}
