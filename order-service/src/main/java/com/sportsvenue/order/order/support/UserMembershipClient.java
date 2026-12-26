package com.sportsvenue.order.order.support;

import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import com.sportsvenue.order.order.exception.OrderServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * 调用 user-service 内部接口查询当前用户生效（ACTIVE）商家成员归属的客户端。
 */
@Component
public class UserMembershipClient {

    private static final Logger log = LoggerFactory.getLogger(UserMembershipClient.class);
    private static final String SUCCESS_CODE = "SUCCESS";
    private static final String MEMBERSHIP_ACTIVE = "ACTIVE";

    private final RestClient userServiceRestClient;
    private final InternalServiceProperties internalServiceProperties;

    public UserMembershipClient(
            @Qualifier("userServiceRestClient") RestClient userServiceRestClient,
            InternalServiceProperties internalServiceProperties
    ) {
        this.userServiceRestClient = userServiceRestClient;
        this.internalServiceProperties = internalServiceProperties;
    }

    /**
     * 查询用户当前生效（ACTIVE）的商家主体 ID。
     */
    public Optional<Long> getActiveMerchantId(Long userId) {
        try {
            MembershipEnvelope envelope = userServiceRestClient.get()
                    .uri("/internal/users/{userId}/merchant-membership", userId)
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .retrieve()
                    .body(MembershipEnvelope.class);

            if (envelope == null || !SUCCESS_CODE.equals(envelope.code())) {
                throw new OrderServiceUnavailableException("用户服务返回了非预期的商家成员响应");
            }
            MembershipPayload data = envelope.data();
            if (data == null || !MEMBERSHIP_ACTIVE.equals(data.status()) || data.merchantId() == null) {
                return Optional.empty();
            }
            return Optional.of(Long.parseLong(data.merchantId()));
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (NumberFormatException | RestClientException exception) {
            log.error("调用 user-service 查询商家成员关系失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new OrderServiceUnavailableException("用户服务暂不可用，请稍后重试");
        }
    }

    private record MembershipEnvelope(
            String code,
            String message,
            MembershipPayload data
    ) {
    }

    private record MembershipPayload(
            String membershipId,
            String userId,
            String merchantId,
            String status
    ) {
    }
}
