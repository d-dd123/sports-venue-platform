package com.sportsvenue.gateway.security.authz;

import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import com.sportsvenue.gateway.config.GatewayAuthClientProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * 网关调用 user-service 内部授权查询接口（GET /internal/users/{userId}/authorization）的响应式客户端。
 */
@Component
public class UserAuthorizationClient {

    private static final String SUCCESS_CODE = "SUCCESS";

    private final WebClient userServiceWebClient;
    private final InternalServiceProperties internalServiceProperties;
    private final GatewayAuthClientProperties clientProperties;

    public UserAuthorizationClient(
            WebClient userServiceWebClient,
            InternalServiceProperties internalServiceProperties,
            GatewayAuthClientProperties clientProperties
    ) {
        this.userServiceWebClient = userServiceWebClient;
        this.internalServiceProperties = internalServiceProperties;
        this.clientProperties = clientProperties;
    }

    /**
     * 拉取用户权威授权状态；若 user-service 返回 404 则发出 empty，其余 4xx/5xx/超时向上抛出以触发 Fail-Closed 503。
     */
    public Mono<UserAuthorizationSnapshot> fetchAuthorization(Long userId) {
        return userServiceWebClient.get()
                .uri("/internal/users/{userId}/authorization", userId)
                .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                .exchangeToMono(response -> {
                    if (response.statusCode().value() == 404) {
                        return response.releaseBody().then(Mono.empty());
                    }
                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(AuthorizationApiResponse.class)
                                .flatMap(result -> {
                                    if (result == null
                                            || !SUCCESS_CODE.equals(result.code())
                                            || result.data() == null) {
                                        return Mono.error(new IllegalStateException("user-service 返回了无效授权响应"));
                                    }
                                    return Mono.just(result.data());
                                });
                    }
                    return response.createException().flatMap(Mono::error);
                })
                .timeout(clientProperties.getTimeout());
    }

    private record AuthorizationApiResponse(
            String code,
            String message,
            UserAuthorizationSnapshot data
    ) {
    }
}
