package com.sportsvenue.order.order.support;

import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 调用 user-service 内部接口批量读取用户昵称（用于商家/平台只读订单展示，查询异常时降级为空映射）。
 */
@Component
public class UserProfileClient {

    private static final Logger log = LoggerFactory.getLogger(UserProfileClient.class);
    private static final String SUCCESS_CODE = "SUCCESS";

    private final RestClient userServiceRestClient;
    private final InternalServiceProperties internalServiceProperties;

    public UserProfileClient(
            RestClient userServiceRestClient,
            InternalServiceProperties internalServiceProperties
    ) {
        this.userServiceRestClient = userServiceRestClient;
        this.internalServiceProperties = internalServiceProperties;
    }

    /**
     * 批量查询用户昵称映射；调用失败时记录告警并降级返回空映射，不阻断订单查询主流程。
     */
    public Map<Long, String> getNicknames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<Long> distinctIds = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }

        try {
            NicknameBatchEnvelope envelope = userServiceRestClient.post()
                    .uri("/internal/users/nicknames")
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .body(new NicknameBatchRequest(distinctIds))
                    .retrieve()
                    .body(NicknameBatchEnvelope.class);
            if (envelope == null || !SUCCESS_CODE.equals(envelope.code()) || envelope.data() == null) {
                log.warn("调用 user-service 批量查询昵称返回异常响应，count={}", distinctIds.size());
                return Map.of();
            }
            Map<Long, String> result = new HashMap<>(envelope.data().size());
            for (Map.Entry<String, String> entry : envelope.data().entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && !entry.getValue().isBlank()) {
                    result.put(Long.parseLong(entry.getKey()), entry.getValue());
                }
            }
            return result;
        } catch (NumberFormatException | RestClientException exception) {
            log.warn("调用 user-service 批量查询用户昵称失败，count={}，错误类型={}",
                    distinctIds.size(), exception.getClass().getSimpleName());
            return Map.of();
        }
    }

    /**
     * 查询单个用户昵称。
     */
    public String getNickname(Long userId) {
        if (userId == null) {
            return null;
        }
        return getNicknames(List.of(userId)).get(userId);
    }

    private record NicknameBatchRequest(List<Long> userIds) {
    }

    private record NicknameBatchEnvelope(
            String code,
            String message,
            Map<String, String> data
    ) {
    }
}
