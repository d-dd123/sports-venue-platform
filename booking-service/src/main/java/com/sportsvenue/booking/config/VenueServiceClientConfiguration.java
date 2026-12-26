package com.sportsvenue.booking.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 配置调用 venue-service 内部接口的同步 RestClient（基于 JDK 21 HttpClient 连接复用与连接/读超时分离）。
 */
@Configuration
@EnableConfigurationProperties(VenueServiceClientProperties.class)
public class VenueServiceClientConfiguration {

    private static final Duration MAX_CONNECT_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    public RestClient venueServiceRestClient(
            RestClient.Builder builder,
            VenueServiceClientProperties properties
    ) {
        Duration readTimeout = properties.getTimeout();
        Duration connectTimeout = readTimeout.compareTo(MAX_CONNECT_TIMEOUT) < 0
                ? readTimeout
                : MAX_CONNECT_TIMEOUT;

        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);

        return builder
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
