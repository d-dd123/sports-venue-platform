package com.sportsvenue.booking.shared.support;

import com.sportsvenue.booking.shared.exception.BookingServiceUnavailableException;
import com.sportsvenue.booking.shared.exception.BookingValidationException;
import com.sportsvenue.booking.shared.exception.VenueNotAvailableException;
import com.sportsvenue.booking.shared.support.VenueRulesCacheSupport.RulesCacheLookup;
import com.sportsvenue.common.auth.verifier.InternalServiceProperties;
import com.sportsvenue.common.auth.verifier.ServiceKeyVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 调用 venue-service 内部接口查询场馆指定营业日有效预约规则的客户端。
 */
@Component
public class VenueRulesClient {

    private static final Logger log = LoggerFactory.getLogger(VenueRulesClient.class);
    private static final String SUCCESS_CODE = "SUCCESS";

    private final RestClient venueServiceRestClient;
    private final InternalServiceProperties internalServiceProperties;
    private final VenueRulesCacheSupport venueRulesCacheSupport;

    public VenueRulesClient(
            @Qualifier("venueServiceRestClient") RestClient venueServiceRestClient,
            InternalServiceProperties internalServiceProperties,
            VenueRulesCacheSupport venueRulesCacheSupport
    ) {
        this.venueServiceRestClient = venueServiceRestClient;
        this.internalServiceProperties = internalServiceProperties;
        this.venueRulesCacheSupport = venueRulesCacheSupport;
    }

    /**
     * 查询场馆指定营业日的有效预约规则快照：
     * 优先只读命中共享 Redis 快照（0 HTTP、0 venue_db SQL），未命中或 Redis 异常时回源 venue-service 并由源端回填缓存。
     */
    public VenueBookingRulesPayload getVenueBookingRules(Long venueId, LocalDate businessDate) {
        RulesCacheLookup cached = venueRulesCacheSupport.getCachedRules(venueId, businessDate);
        if (cached instanceof RulesCacheLookup.Hit hit) {
            return hit.payload();
        }
        if (cached instanceof RulesCacheLookup.NotFound) {
            throw new VenueNotAvailableException("场馆不存在或暂未上架");
        }

        try {
            VenueRulesEnvelope envelope = venueServiceRestClient.get()
                    .uri("/internal/venues/{venueId}/booking-rules?businessDate={businessDate}",
                            venueId, businessDate.toString())
                    .header(ServiceKeyVerifier.HEADER_NAME, internalServiceProperties.getServiceKey())
                    .retrieve()
                    .body(VenueRulesEnvelope.class);

            if (envelope == null || !SUCCESS_CODE.equals(envelope.code()) || envelope.data() == null) {
                throw new BookingServiceUnavailableException("场馆服务返回了非预期的规则快照响应");
            }
            return envelope.data();
        } catch (HttpClientErrorException.NotFound exception) {
            throw new VenueNotAvailableException("场馆不存在或暂未上架");
        } catch (HttpClientErrorException.BadRequest exception) {
            throw new BookingValidationException("场馆预约查询日期参数无效");
        } catch (RestClientException exception) {
            log.error("调用 venue-service 获取场馆规则快照失败，venueId={}，businessDate={}，错误类型={}",
                    venueId, businessDate, exception.getClass().getSimpleName());
            throw new BookingServiceUnavailableException("场馆服务暂不可用，请稍后重试");
        }
    }

    private record VenueRulesEnvelope(
            String code,
            String message,
            VenueBookingRulesPayload data
    ) {
    }

    public record VenueBookingRulesPayload(
            String venueId,
            String merchantId,
            String venueName,
            String zoneId,
            String venueStatus,
            List<String> sportTypes,
            LocalDate businessDate,
            boolean isOpen,
            String openTime,
            String closeTime,
            boolean isSpecialDate,
            String scheduleRemark,
            List<VenueRuleCourtPayload> courts,
            List<VenuePriceRulePayload> priceRules
    ) {
    }

    public record VenueRuleCourtPayload(
            String courtId,
            String courtCode,
            String sportType
    ) {
    }

    public record VenuePriceRulePayload(
            String priceRuleId,
            String priceScope,
            String sportType,
            String courtId,
            String calendarScope,
            Integer weekday,
            LocalDate businessDate,
            String startTime,
            String endTime,
            BigDecimal amount
    ) {
    }
}
