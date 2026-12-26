package com.sportsvenue.gateway.security.authz;

import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import com.sportsvenue.common.web.RequestIdContext;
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
    private static final String CODE_USER_NOT_FOUND = "USER_NOT_FOUND";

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
     * 拉取用户权威授权状态；仅当 user-service 返回业务 404（code=USER_NOT_FOUND）时发出 empty，
     * 非业务 404、空响应体 2xx 及其他 4xx/5xx/超时均向上抛出异常以触发 Fail-Closed 503。
     */
    public Mono<UserAuthorizationSnapshot> fetchAuthorization(Long userId, String requestId) {
        return userServiceWebClient.get()
                .uri("/internal/users/{userId}/authorization", userId)
                .headers(headers -> {
                    headers.set(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey());
                    if (requestId != null && !requestId.isBlank()) {
                        headers.set(RequestIdContext.HEADER_NAME, requestId);
                    }
                })
                .exchangeToMono(response -> {
                    if (response.statusCode().value() == 404) {
                        return response.bodyToMono(AuthorizationApiResponse.class)
                                .switchIfEmpty(Mono.error(new IllegalStateException("user-service 返回了空响应体 404")))
                                .flatMap(result -> {
                                    if (CODE_USER_NOT_FOUND.equals(result.code())) {
                                        return Mono.empty();
                                    }
                                    return Mono.error(new IllegalStateException(
                                            "user-service 返回了非业务 404 响应，code=" + result.code()
                                    ));
                                });
                    }
                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(AuthorizationApiResponse.class)
                                .switchIfEmpty(Mono.error(new IllegalStateException("user-service 返回了空响应体授权响应")))
                                .flatMap(result -> {
                                    if (!SUCCESS_CODE.equals(result.code()) || result.data() == null) {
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
