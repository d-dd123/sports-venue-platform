package com.sportsvenue.booking.booking.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 调用 order-service 内部接口创建待支付订单与按预约反查订单权威状态的客户端。
 */
@Component
public class OrderServiceClient {

    private static final Logger log = LoggerFactory.getLogger(OrderServiceClient.class);
    private static final String SUCCESS_CODE = "SUCCESS";
    private static final String CODE_IN_PROGRESS = "ORDER_CREATION_IN_PROGRESS";
    private static final String CODE_REFUND_IN_PROGRESS = "ORDER_REFUND_IN_PROGRESS";
    private static final String CODE_ALREADY_REFUNDED = "ORDER_ALREADY_REFUNDED";
    private static final String CODE_ORDER_NOT_FOUND = "ORDER_NOT_FOUND";
    private static final Set<Integer> DETERMINISTIC_REJECT_STATUSES = Set.of(400, 409, 422);

    private final RestClient orderServiceRestClient;
    private final InternalServiceProperties internalServiceProperties;
    private final ObjectMapper objectMapper;

    public OrderServiceClient(
            @Qualifier("orderServiceRestClient") RestClient orderServiceRestClient,
            InternalServiceProperties internalServiceProperties,
            ObjectMapper objectMapper
    ) {
        this.orderServiceRestClient = orderServiceRestClient;
        this.internalServiceProperties = internalServiceProperties;
        this.objectMapper = objectMapper;
    }

    /**
     * 调用 order-service 幂等建单，严格区分“成功 / 确定性拒绝(4xx) / 结果未知(超时/5xx/处理中)”。
     */
    public CreateOrderOutcome createOrder(String idempotencyKey, CreateOrderCommand command) {
        try {
            OrderDetailEnvelope envelope = orderServiceRestClient.post()
                    .uri("/internal/orders")
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .header("Idempotency-Key", idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(command)
                    .retrieve()
                    .body(OrderDetailEnvelope.class);

            if (envelope == null || !SUCCESS_CODE.equals(envelope.code()) || envelope.data() == null) {
                return new CreateOrderOutcome.Unknown("UNEXPECTED_ORDER_RESPONSE", "订单服务返回了非预期响应");
            }
            OrderDetailPayload data = envelope.data();
            return new CreateOrderOutcome.Succeeded(
                    Long.parseLong(data.orderId()),
                    data.orderNo(),
                    data.paymentDeadline()
            );
        } catch (HttpClientErrorException ex) {
            int statusCode = ex.getStatusCode().value();
            ErrorBody errorBody = parseErrorBody(ex.getResponseBodyAsString());
            if (!isDeterministicCreateRejection(statusCode, errorBody)) {
                log.warn("调用 order-service 建单结果待收敛，bookingId={}，status={}，code={}",
                        command.bookingId(), statusCode, errorBody.code());
                return new CreateOrderOutcome.Unknown(
                        errorBody.code() != null ? errorBody.code() : "HTTP_" + statusCode,
                        errorBody.message() != null ? errorBody.message() : "订单处理中"
                );
            }
            return new CreateOrderOutcome.Rejected(
                    statusCode,
                    errorBody.code(),
                    errorBody.message() != null ? errorBody.message() : "订单创建被拒绝"
            );
        } catch (RestClientException | NumberFormatException ex) {
            log.warn("调用 order-service 建单发生异常（结果未知，进入补偿），bookingId={}，error={}",
                    command.bookingId(), ex.getClass().getSimpleName());
            return new CreateOrderOutcome.Unknown(ex.getClass().getSimpleName(), "订单服务通信超时或暂不可用");
        }
    }

    /**
     * 按预约 ID 反查订单权威状态，供补偿与僵尸预约对账使用。
     */
    public OrderLookupOutcome getOrderByBookingId(Long bookingId) {
        try {
            OrderStatusEnvelope envelope = orderServiceRestClient.get()
                    .uri("/internal/orders/by-booking/{bookingId}", bookingId)
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .retrieve()
                    .body(OrderStatusEnvelope.class);

            if (envelope == null || !SUCCESS_CODE.equals(envelope.code()) || envelope.data() == null) {
                return new OrderLookupOutcome.Unavailable("UNEXPECTED_ORDER_RESPONSE");
            }
            return new OrderLookupOutcome.Found(envelope.data());
        } catch (HttpClientErrorException.NotFound ex) {
            ErrorBody errorBody = parseErrorBody(ex.getResponseBodyAsString());
            if (CODE_ORDER_NOT_FOUND.equals(errorBody.code())) {
                return new OrderLookupOutcome.NotFound();
            }
            log.warn("反查订单状态收到非业务 404，视为暂不可用，bookingId={}，code={}", bookingId, errorBody.code());
            return new OrderLookupOutcome.Unavailable(
                    errorBody.code() != null ? errorBody.code() : "HTTP_404_NON_BUSINESS"
            );
        } catch (RestClientException ex) {
            log.warn("反查订单状态失败，bookingId={}，error={}", bookingId, ex.getClass().getSimpleName());
            return new OrderLookupOutcome.Unavailable(ex.getClass().getSimpleName());
        }
    }

    /**
     * 调用 order-service 对已支付订单发起全额退款，区分“成功 / 已退款 / 确定性拒绝 / 结果未知”。
     */
    public RefundOrderOutcome refundOrder(Long orderId, String idempotencyKey, RefundOrderCommand command) {
        try {
            OrderRefundEnvelope envelope = orderServiceRestClient.post()
                    .uri("/internal/orders/{orderId}/refund", orderId)
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .header("Idempotency-Key", idempotencyKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(command)
                    .retrieve()
                    .body(OrderRefundEnvelope.class);

            if (envelope == null || !SUCCESS_CODE.equals(envelope.code()) || envelope.data() == null || envelope.data().refund() == null) {
                return new RefundOrderOutcome.Unknown("UNEXPECTED_REFUND_RESPONSE", "订单退款返回了非预期响应");
            }
            OrderRefundPayload data = envelope.data();
            return new RefundOrderOutcome.Succeeded(
                    Long.parseLong(data.refund().refundId()),
                    data.refund().refundNo(),
                    data.refundStatus(),
                    data.refundedAmount(),
                    data.refundedAt()
            );
        } catch (HttpClientErrorException ex) {
            int statusCode = ex.getStatusCode().value();
            ErrorBody errorBody = parseErrorBody(ex.getResponseBodyAsString());
            if (CODE_ALREADY_REFUNDED.equals(errorBody.code())) {
                return new RefundOrderOutcome.AlreadyRefunded(
                        errorBody.code(),
                        errorBody.message() != null ? errorBody.message() : "订单已完成退款"
                );
            }
            if (!isDeterministicRefundRejection(statusCode, errorBody)) {
                log.warn("调用 order-service 退款结果待收敛，orderId={}，status={}，code={}",
                        orderId, statusCode, errorBody.code());
                return new RefundOrderOutcome.Unknown(
                        errorBody.code() != null ? errorBody.code() : "HTTP_" + statusCode,
                        errorBody.message() != null ? errorBody.message() : "订单退款处理中"
                );
            }
            return new RefundOrderOutcome.Rejected(
                    statusCode,
                    errorBody.code(),
                    errorBody.message() != null ? errorBody.message() : "订单退款被拒绝"
            );
        } catch (RestClientException | NumberFormatException ex) {
            log.warn("调用 order-service 退款发生异常（结果未知，保持 CANCEL_PENDING 并进入补偿），orderId={}，error={}",
                    orderId, ex.getClass().getSimpleName());
            return new RefundOrderOutcome.Unknown(ex.getClass().getSimpleName(), "订单服务通信超时或暂不可用");
        }
    }

    private boolean isDeterministicCreateRejection(int statusCode, ErrorBody errorBody) {
        if (errorBody.code() == null || CODE_IN_PROGRESS.equals(errorBody.code())) {
            return false;
        }
        return DETERMINISTIC_REJECT_STATUSES.contains(statusCode);
    }

    private boolean isDeterministicRefundRejection(int statusCode, ErrorBody errorBody) {
        if (errorBody.code() == null || CODE_REFUND_IN_PROGRESS.equals(errorBody.code())) {
            return false;
        }
        if (statusCode == 404) {
            return CODE_ORDER_NOT_FOUND.equals(errorBody.code());
        }
        return DETERMINISTIC_REJECT_STATUSES.contains(statusCode);
    }

    private ErrorBody parseErrorBody(String body) {
        if (body == null || body.isBlank()) {
            return new ErrorBody(null, null);
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            String rawCode = root.hasNonNull("code") ? root.get("code").asText().trim() : null;
            String code = (rawCode == null || rawCode.isEmpty()) ? null : rawCode;
            String rawMessage = root.hasNonNull("message") ? root.get("message").asText().trim() : null;
            String message = (rawMessage == null || rawMessage.isEmpty()) ? null : rawMessage;
            return new ErrorBody(code, message);
        } catch (Exception ignored) {
            return new ErrorBody(null, null);
        }
    }

    private record ErrorBody(String code, String message) {
    }

    private record OrderDetailEnvelope(String code, String message, OrderDetailPayload data) {
    }

    private record OrderDetailPayload(
            String orderId,
            String orderNo,
            String bookingId,
            String orderStatus,
            Instant paymentDeadline
    ) {
    }

    private record OrderStatusEnvelope(String code, String message, OrderStatusPayload data) {
    }

    private record OrderRefundEnvelope(String code, String message, OrderRefundPayload data) {
    }

    private record OrderRefundPayload(
            String orderId,
            String orderNo,
            String bookingId,
            String orderStatus,
            String refundStatus,
            BigDecimal refundedAmount,
            Instant refundedAt,
            RefundRecordPayload refund
    ) {
    }

    private record RefundRecordPayload(
            String refundId,
            String refundNo,
            String refundStatus,
            BigDecimal amount,
            Instant completedAt
    ) {
    }

    public record RefundOrderCommand(
            String bookingId,
            String userId,
            String reason
    ) {
    }

    public record CreateOrderCommand(
            String bookingId,
            String userId,
            String venueId,
            String courtId,
            String merchantIdSnapshot,
            String venueNameSnapshot,
            String courtCodeSnapshot,
            String sportTypeSnapshot,
            LocalDate businessDate,
            String venueZoneId,
            BigDecimal totalAmount,
            List<CreateOrderSlotCommand> slots
    ) {
    }

    public record CreateOrderSlotCommand(
            String bookingSlotId,
            String courtId,
            Instant slotStartAtUtc,
            BigDecimal unitAmount
    ) {
    }

    public record OrderStatusPayload(
            String orderId,
            String orderNo,
            String bookingId,
            String userId,
            String orderStatus,
            String refundStatus,
            BigDecimal refundedAmount,
            String closeReason,
            Instant paymentDeadline,
            BigDecimal totalAmount,
            Instant paidAt,
            Instant refundedAt,
            Instant closedAt,
            Instant createdAt
    ) {
    }

    public sealed interface RefundOrderOutcome permits RefundOrderOutcome.Succeeded, RefundOrderOutcome.AlreadyRefunded, RefundOrderOutcome.Rejected, RefundOrderOutcome.Unknown {
        record Succeeded(
                Long refundId,
                String refundNo,
                String refundStatus,
                BigDecimal refundAmount,
                Instant refundedAt
        ) implements RefundOrderOutcome {
        }

        record AlreadyRefunded(String code, String message) implements RefundOrderOutcome {
        }

        record Rejected(int statusCode, String code, String message) implements RefundOrderOutcome {
        }

        record Unknown(String errorCode, String message) implements RefundOrderOutcome {
        }
    }

    public sealed interface CreateOrderOutcome permits CreateOrderOutcome.Succeeded, CreateOrderOutcome.Rejected, CreateOrderOutcome.Unknown {
        record Succeeded(Long orderId, String orderNo, Instant paymentDeadline) implements CreateOrderOutcome {
        }

        record Rejected(int statusCode, String code, String message) implements CreateOrderOutcome {
        }

        record Unknown(String errorCode, String message) implements CreateOrderOutcome {
        }
    }

    public sealed interface OrderLookupOutcome permits OrderLookupOutcome.Found, OrderLookupOutcome.NotFound, OrderLookupOutcome.Unavailable {
        record Found(OrderStatusPayload order) implements OrderLookupOutcome {
        }

        record NotFound() implements OrderLookupOutcome {
        }

        record Unavailable(String errorCode) implements OrderLookupOutcome {
        }
    }
}
