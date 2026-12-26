package com.sportsvenue.venue.shared.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 场馆发现、详情与预约规则快照共享 Redis 缓存管理器：
 * 1) 通过单场馆版本号 {@code venue:ver:{venueId}} 与列表版本号 {@code venue:list:ver} 实现 O(1) 逻辑失效，
 *    避免 KEYS/SCAN 扫描，且天然兼容 Redis Cluster；
 * 2) 写操作统一通过 {@code afterCommit} 递增版本号，回填缓存使用查库前读取的版本号，彻底杜绝旧值覆盖新版本；
 * 3) Redis 异常时降级直连 MySQL，不中断正常场馆浏览与预约。
 */
@Component
public class VenueCacheSupport {

    private static final Logger log = LoggerFactory.getLogger(VenueCacheSupport.class);

    public static final String VENUE_VER_KEY_PREFIX = "venue:ver:";
    public static final String VENUE_LIST_VER_KEY = "venue:list:ver";
    public static final String VENUE_RULES_KEY_PREFIX = "venue:rules:";
    public static final String VENUE_DETAIL_KEY_PREFIX = "venue:detail:";
    public static final String VENUE_LIST_KEY_PREFIX = "venue:list:";
    public static final String NOT_FOUND_MARKER = "__NOT_FOUND__";

    private static final long SNAPSHOT_TTL_SECONDS = 300L;
    private static final long SNAPSHOT_JITTER_SECONDS = 30L;
    private static final long LIST_TTL_SECONDS = 60L;
    private static final long LIST_JITTER_SECONDS = 10L;
    private static final long NEGATIVE_TTL_SECONDS = 30L;
    private static final int MAX_CACHED_LIST_PAGE = 5;

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public VenueCacheSupport(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public long getVenueVersion(Long venueId) {
        if (venueId == null) {
            return 0L;
        }
        return readVersion(VENUE_VER_KEY_PREFIX + venueId);
    }

    public long getPublicListVersion() {
        return readVersion(VENUE_LIST_VER_KEY);
    }

    public boolean isCacheableListPage(int page) {
        return page >= 1 && page <= MAX_CACHED_LIST_PAGE;
    }

    public <T> CacheLookup<T> getVenueDetail(Long venueId, long version, Class<T> type) {
        return getJson(detailKey(venueId, version), type);
    }

    public void putVenueDetail(Long venueId, long version, Object value) {
        putJson(detailKey(venueId, version), value, jitteredDuration(SNAPSHOT_TTL_SECONDS, SNAPSHOT_JITTER_SECONDS));
    }

    public void putVenueDetailNotFound(Long venueId, long version) {
        putRaw(detailKey(venueId, version), NOT_FOUND_MARKER, Duration.ofSeconds(NEGATIVE_TTL_SECONDS));
    }

    public <T> CacheLookup<T> getBookingRules(Long venueId, long version, LocalDate businessDate, Class<T> type) {
        return getJson(rulesKey(venueId, version, businessDate), type);
    }

    public void putBookingRules(Long venueId, long version, LocalDate businessDate, Object value) {
        putJson(
                rulesKey(venueId, version, businessDate),
                value,
                jitteredDuration(SNAPSHOT_TTL_SECONDS, SNAPSHOT_JITTER_SECONDS)
        );
    }

    public void putBookingRulesNotFound(Long venueId, long version, LocalDate businessDate) {
        putRaw(rulesKey(venueId, version, businessDate), NOT_FOUND_MARKER, Duration.ofSeconds(NEGATIVE_TTL_SECONDS));
    }

    public <T> CacheLookup<T> getPublicVenueList(
            long listVersion,
            String canonicalQuery,
            TypeReference<T> typeReference
    ) {
        return getJson(listKey(listVersion, canonicalQuery), typeReference);
    }

    public void putPublicVenueList(long listVersion, String canonicalQuery, Object value) {
        putJson(
                listKey(listVersion, canonicalQuery),
                value,
                jitteredDuration(LIST_TTL_SECONDS, LIST_JITTER_SECONDS)
        );
    }

    /**
     * 在当前事务提交后递增指定场馆版本号（按需同时递增公开列表版本号）；无活跃事务时立即执行。
     */
    public void evictVenueAfterCommit(Long venueId, boolean affectPublicList) {
        if (venueId == null && !affectPublicList) {
            return;
        }
        Set<Long> ids = venueId == null ? Set.of() : Set.of(venueId);
        evictVenuesAfterCommit(ids, affectPublicList);
    }

    /**
     * 在当前事务提交后批量递增多个场馆版本号（如商家停用/恢复影响名下全部场馆）。
     */
    public void evictVenuesAfterCommit(Collection<Long> venueIds, boolean affectPublicList) {
        Set<Long> distinctIds = new LinkedHashSet<>();
        if (venueIds != null) {
            for (Long id : venueIds) {
                if (id != null) {
                    distinctIds.add(id);
                }
            }
        }
        if (distinctIds.isEmpty() && !affectPublicList) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            bumpVersionsBestEffort(distinctIds, affectPublicList);
                        }
                    }
            );
            return;
        }
        bumpVersionsBestEffort(distinctIds, affectPublicList);
    }

    private void bumpVersionsBestEffort(Set<Long> venueIds, boolean affectPublicList) {
        try {
            for (Long venueId : venueIds) {
                redis.opsForValue().increment(VENUE_VER_KEY_PREFIX + venueId);
            }
            if (affectPublicList) {
                redis.opsForValue().increment(VENUE_LIST_VER_KEY);
            }
        } catch (RuntimeException exception) {
            log.warn("递增场馆缓存版本号失败（将由短 TTL 兜底），venueCount={}，affectList={}，错误类型={}",
                    venueIds.size(), affectPublicList, exception.getClass().getSimpleName());
        }
    }

    private long readVersion(String key) {
        try {
            String raw = redis.opsForValue().get(key);
            if (raw == null || raw.isBlank()) {
                return 0L;
            }
            return Long.parseLong(raw.trim());
        } catch (RuntimeException exception) {
            log.warn("读取场馆缓存版本号失败，将降级回源 DB，key={}，错误类型={}",
                    key, exception.getClass().getSimpleName());
            return -1L;
        }
    }

    private <T> CacheLookup<T> getJson(String key, Class<T> type) {
        String raw = readRaw(key);
        if (raw == null) {
            return CacheLookup.miss();
        }
        if (NOT_FOUND_MARKER.equals(raw)) {
            return CacheLookup.notFound();
        }
        try {
            T parsed = objectMapper.readValue(raw, type);
            return parsed == null ? CacheLookup.miss() : CacheLookup.hit(parsed);
        } catch (JsonProcessingException exception) {
            log.warn("反序列化场馆缓存失败，将回源 DB，key={}", key);
            return CacheLookup.miss();
        }
    }

    private <T> CacheLookup<T> getJson(String key, TypeReference<T> typeReference) {
        String raw = readRaw(key);
        if (raw == null) {
            return CacheLookup.miss();
        }
        if (NOT_FOUND_MARKER.equals(raw)) {
            return CacheLookup.notFound();
        }
        try {
            T parsed = objectMapper.readValue(raw, typeReference);
            return parsed == null ? CacheLookup.miss() : CacheLookup.hit(parsed);
        } catch (JsonProcessingException exception) {
            log.warn("反序列化场馆列表缓存失败，将回源 DB，key={}", key);
            return CacheLookup.miss();
        }
    }

    private String readRaw(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (RuntimeException exception) {
            log.warn("读取场馆 Redis 缓存失败，将降级回源 DB，key={}，错误类型={}",
                    key, exception.getClass().getSimpleName());
            return null;
        }
    }

    private void putJson(String key, Object value, Duration ttl) {
        if (value == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            putRaw(key, json, ttl);
        } catch (JsonProcessingException exception) {
            log.warn("序列化场馆缓存失败，key={}", key, exception);
        }
    }

    private void putRaw(String key, String raw, Duration ttl) {
        try {
            redis.opsForValue().set(key, raw, ttl);
        } catch (RuntimeException exception) {
            log.warn("写入场馆 Redis 缓存失败，key={}，错误类型={}",
                    key, exception.getClass().getSimpleName());
        }
    }

    private Duration jitteredDuration(long baseSeconds, long jitterSeconds) {
        long ttl = baseSeconds + ThreadLocalRandom.current().nextLong(-jitterSeconds, jitterSeconds + 1L);
        return Duration.ofSeconds(Math.max(5L, ttl));
    }

    private String detailKey(Long venueId, long version) {
        return VENUE_DETAIL_KEY_PREFIX + venueId + ":" + version;
    }

    private String rulesKey(Long venueId, long version, LocalDate businessDate) {
        return VENUE_RULES_KEY_PREFIX + venueId + ":" + version + ":" + businessDate;
    }

    private String listKey(long listVersion, String canonicalQuery) {
        return VENUE_LIST_KEY_PREFIX + listVersion + ":" + sha256Hex(canonicalQuery);
    }

    private String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", exception);
        }
    }

    public sealed interface CacheLookup<T> permits CacheLookup.Hit, CacheLookup.NotFound, CacheLookup.Miss {

        record Hit<T>(T value) implements CacheLookup<T> {
        }

        record NotFound<T>() implements CacheLookup<T> {
        }

        record Miss<T>() implements CacheLookup<T> {
        }

        static <T> CacheLookup<T> hit(T value) {
            return new Hit<>(value);
        }

        static <T> CacheLookup<T> notFound() {
            return new NotFound<>();
        }

        static <T> CacheLookup<T> miss() {
            return new Miss<>();
        }
    }
}
