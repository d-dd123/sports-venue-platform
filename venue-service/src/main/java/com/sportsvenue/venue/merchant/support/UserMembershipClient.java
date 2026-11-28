package com.sportsvenue.venue.merchant.support;

import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import com.sportsvenue.venue.merchant.exception.MerchantNotFoundException;
import com.sportsvenue.venue.merchant.exception.MerchantServiceUnavailableException;
import com.sportsvenue.venue.merchant.exception.MerchantStateConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;

/**
 * 调用 user-service 内部接口激活商家成员关系与 MERCHANT 角色的客户端。
 */
@Component
public class UserMembershipClient {

    private static final Logger log =
            LoggerFactory.getLogger(UserMembershipClient.class);

    private static final String SUCCESS_CODE = "SUCCESS";

    private final RestClient userServiceRestClient;
    private final InternalServiceProperties internalServiceProperties;

    public UserMembershipClient(
            RestClient userServiceRestClient,
            InternalServiceProperties internalServiceProperties
    ) {
        this.userServiceRestClient = userServiceRestClient;
        this.internalServiceProperties = internalServiceProperties;
    }

    /**
     * 审核通过后同步调用 user-service 绑定成员关系、授予 MERCHANT 角色并递增 token_version。
     */
    public void activateMerchantMembership(Long userId, Long merchantId, Long operatorUserId) {
        ActivateMembershipPayload payload = new ActivateMembershipPayload(
                userId.toString(),
                merchantId.toString(),
                operatorUserId.toString()
        );

        try {
            ActivateMembershipEnvelope envelope = userServiceRestClient.post()
                    .uri("/internal/merchant-memberships")
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(ActivateMembershipEnvelope.class);

            if (envelope == null || !SUCCESS_CODE.equals(envelope.code()) || envelope.data() == null) {
                throw new MerchantServiceUnavailableException("用户服务返回了非预期的成员激活响应");
            }
        } catch (HttpClientErrorException.Conflict exception) {
            throw new MerchantStateConflictException("申请人账号状态或商家成员绑定冲突");
        } catch (HttpClientErrorException.NotFound exception) {
            throw new MerchantNotFoundException("申请人账号不存在");
        } catch (RestClientException exception) {
            log.error("调用 user-service 激活商家成员关系失败，userId={}，merchantId={}，错误类型={}",
                    userId, merchantId, exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("用户服务暂不可用，请稍后重试");
        }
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
                throw new MerchantServiceUnavailableException("用户服务返回了非预期的商家成员响应");
            }
            MembershipPayload data = envelope.data();
            if (data == null || !"ACTIVE".equals(data.status()) || data.merchantId() == null) {
                return Optional.empty();
            }
            return Optional.of(Long.parseLong(data.merchantId()));
        } catch (HttpClientErrorException.NotFound exception) {
            return Optional.empty();
        } catch (NumberFormatException | RestClientException exception) {
            log.error("调用 user-service 查询商家成员关系失败，userId={}，错误类型={}",
                    userId, exception.getClass().getSimpleName());
            throw new MerchantServiceUnavailableException("用户服务暂不可用，请稍后重试");
        }
    }

    private record ActivateMembershipPayload(
            String userId,
            String merchantId,
            String operatorUserId
    ) {
    }

    private record ActivateMembershipEnvelope(
            String code,
            String message,
            Object data
    ) {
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
