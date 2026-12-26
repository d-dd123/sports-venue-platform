package com.sportsvenue.booking.shared.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportsvenue.booking.shared.support.VenueRulesClient.VenueBookingRulesPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * booking-service 只读访问 venue-service 维护的共享 Redis 预约规则快照缓存：
 * - Key 与 venue-service {@code VenueCacheSupport} 严格对齐：{@code venue:ver:{venueId}} 与 {@code venue:rules:{venueId}:{ver}:{businessDate}}；
 * - 命中直接返回规则快照或负缓存（零跨服务 HTTP、零 venue_db SQL）；
 * - 未命中或 Redis 异常时降级返回 Miss，由 {@link VenueRulesClient} 回源 venue-service 并在源端回填缓存。
 */
@Component
public class VenueRulesCacheSupport {

    private static final Logger log = LoggerFactory.getLogger(VenueRulesCacheSupport.class);
    private static final String VENUE_VER_KEY_PREFIX = "venue:ver:";
    private static final String VENUE_RULES_KEY_PREFIX = "venue:rules:";
    private static final String NOT_FOUND_MARKER = "__NOT_FOUND__";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public VenueRulesCacheSupport(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public RulesCacheLookup getCachedRules(Long venueId, LocalDate businessDate) {
        if (venueId == null || businessDate == null) {
            return RulesCacheLookup.miss();
        }
        String verKey = VENUE_VER_KEY_PREFIX + venueId;
        final long version;
        try {
            String rawVer = redis.opsForValue().get(verKey);
            version = (rawVer == null || rawVer.isBlank()) ? 0L : Long.parseLong(rawVer.trim());
        } catch (RuntimeException exception) {
            log.warn("读取共享场馆缓存版本号失败，将降级直连 venue-service，venueId={}，错误类型={}",
                    venueId, exception.getClass().getSimpleName());
            return RulesCacheLookup.miss();
        }

        String rulesKey = VENUE_RULES_KEY_PREFIX + venueId + ":" + version + ":" + businessDate;
        final String rawPayload;
        try {
            rawPayload = redis.opsForValue().get(rulesKey);
        } catch (RuntimeException exception) {
            log.warn("读取共享场馆规则快照失败，将降级直连 venue-service，key={}，错误类型={}",
                    rulesKey, exception.getClass().getSimpleName());
            return RulesCacheLookup.miss();
        }

        if (rawPayload == null || rawPayload.isBlank()) {
            return RulesCacheLookup.miss();
        }
        if (NOT_FOUND_MARKER.equals(rawPayload)) {
            return RulesCacheLookup.notFound();
        }
        try {
            VenueBookingRulesPayload payload = objectMapper.readValue(rawPayload, VenueBookingRulesPayload.class);
            return payload == null ? RulesCacheLookup.miss() : RulesCacheLookup.hit(payload);
        } catch (JsonProcessingException exception) {
            log.warn("反序列化共享场馆规则快照失败，将回源 venue-service，key={}", rulesKey);
            return RulesCacheLookup.miss();
        }
    }

    public sealed interface RulesCacheLookup
            permits RulesCacheLookup.Hit, RulesCacheLookup.NotFound, RulesCacheLookup.Miss {

        record Hit(VenueBookingRulesPayload payload) implements RulesCacheLookup {
        }

        record NotFound() implements RulesCacheLookup {
        }

        record Miss() implements RulesCacheLookup {
        }

        static RulesCacheLookup hit(VenueBookingRulesPayload payload) {
            return new Hit(payload);
        }

        static RulesCacheLookup notFound() {
            return new NotFound();
        }

        static RulesCacheLookup miss() {
            return new Miss();
        }
    }
}
