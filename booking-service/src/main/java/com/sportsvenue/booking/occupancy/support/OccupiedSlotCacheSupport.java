package com.sportsvenue.booking.occupancy.support;

import com.sportsvenue.booking.occupancy.constant.OccupancyStatus;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotOwnerRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 热点时间片已占状态短缓存管理器：
 * 1) Key 格式为 {@code booking:slot:occupied:{courtId}:{slotEpochSec}}，Value 保存占座人 {@code userId}；
 * 2) 抢单前通过单次 MGET 过滤非本人已占片（0 SQL 返回 409），同时放行本人请求核查幂等重放；
 * 3) HELD 占用按 {@code min(30s, holdExpiresAt 剩余秒数)} 设短 TTL、CONFIRMED 固定 30s，
 *    且全部占用释放路径在 {@code afterCommit} 主动删除，兼顾高并发削峰与释放即时性；
 * 4) Redis 异常时静默降级至 MySQL {@code occupancy_slot} 主键查验，绝不阻断业务或造成超卖。
 */
@Component
public class OccupiedSlotCacheSupport {

    private static final Logger log = LoggerFactory.getLogger(OccupiedSlotCacheSupport.class);
    private static final String OCCUPIED_KEY_PREFIX = "booking:slot:occupied:";
    private static final long OCCUPIED_TTL_SECONDS = 30L;

    private final StringRedisTemplate redis;
    private final Clock clock;

    public OccupiedSlotCacheSupport(StringRedisTemplate redis, Clock applicationClock) {
        this.redis = redis;
        this.clock = applicationClock;
    }

    /**
     * 批量只读检查目标连续时间片是否已被占用：
     * - 任一片被其他用户占用 -> {@link OccupiedLookup.OccupiedByOther}（可直接 0 SQL 拒绝）；
     * - 存在已占片且全部属于当前用户 -> {@link OccupiedLookup.OccupiedBySelf}（交由幂等表判断重放或冲突）；
     * - Redis 未命中或不可用 -> {@link OccupiedLookup.Miss}（回退至 MySQL 主键快检）。
     */
    public OccupiedLookup lookupOccupied(
            Long courtId,
            List<Instant> sortedSlotStarts,
            Long currentUserId
    ) {
        if (courtId == null || sortedSlotStarts == null || sortedSlotStarts.isEmpty()) {
            return OccupiedLookup.miss();
        }
        List<String> keys = new ArrayList<>(sortedSlotStarts.size());
        for (Instant slotStart : sortedSlotStarts) {
            keys.add(buildKey(courtId, slotStart));
        }

        final List<String> values;
        try {
            values = redis.opsForValue().multiGet(keys);
        } catch (RuntimeException ex) {
            log.warn("读取 Redis 已占时间片缓存失败，已降级直查 MySQL，courtId={}，error={}",
                    courtId, ex.getClass().getSimpleName());
            return OccupiedLookup.miss();
        }
        if (values == null || values.isEmpty()) {
            return OccupiedLookup.miss();
        }

        boolean foundSelf = false;
        for (String raw : values) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Long ownerUserId = parseUserId(raw);
            if (ownerUserId == null) {
                continue;
            }
            if (currentUserId == null || !ownerUserId.equals(currentUserId)) {
                return OccupiedLookup.occupiedByOther();
            }
            foundSelf = true;
        }
        return foundSelf ? OccupiedLookup.occupiedBySelf() : OccupiedLookup.miss();
    }

    /**
     * 在占片事务提交后（Redis 多片锁尚未释放前）写入已占短标记，实现放锁后零空窗无缝衔接。
     */
    public void markOccupiedAfterCommit(
            Long courtId,
            List<Instant> slotStarts,
            Long ownerUserId,
            Instant holdExpiresAtUtc
    ) {
        if (courtId == null || ownerUserId == null || slotStarts == null || slotStarts.isEmpty()) {
            return;
        }
        List<Instant> copiedStarts = List.copyOf(slotStarts);
        runAfterCommit(() -> writeOccupiedSlotsBestEffort(courtId, copiedStarts, ownerUserId, holdExpiresAtUtc));
    }

    /**
     * 当第 2 层 MySQL 主键快检查到时间片仍被占用时，按需回填 30s 短缓存挡住后续并发洪峰。
     */
    public void backfillOccupied(List<OccupiedSlotOwnerRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Instant nowUtc = clock.instant();
        try {
            for (OccupiedSlotOwnerRow row : rows) {
                if (row == null || row.courtId() == null || row.slotStartAtUtc() == null || row.ownerUserId() == null) {
                    continue;
                }
                long ttlSeconds = resolveTtlSeconds(row.occupancyStatus(), row.holdExpiresAt(), nowUtc);
                if (ttlSeconds <= 0L) {
                    continue;
                }
                String key = buildKey(row.courtId(), row.slotStartAtUtc().toInstant(ZoneOffset.UTC));
                redis.opsForValue().set(key, row.ownerUserId().toString(), Duration.ofSeconds(ttlSeconds));
            }
        } catch (RuntimeException ex) {
            log.warn("回填 Redis 已占时间片缓存失败（已忽略，不影响业务），rowCount={}，error={}",
                    rows.size(), ex.getClass().getSimpleName());
        }
    }

    /**
     * 在释放 occupancy_slot 的本地事务提交后立即删除对应已占标记，恢复场地实时可约。
     */
    public void evictAfterCommit(Long courtId, Collection<LocalDateTime> slotStartsUtc) {
        if (courtId == null || slotStartsUtc == null || slotStartsUtc.isEmpty()) {
            return;
        }
        Set<String> keys = new LinkedHashSet<>();
        for (LocalDateTime slotStart : slotStartsUtc) {
            if (slotStart != null) {
                keys.add(buildKey(courtId, slotStart.toInstant(ZoneOffset.UTC)));
            }
        }
        if (keys.isEmpty()) {
            return;
        }
        List<String> keyList = List.copyOf(keys);
        runAfterCommit(() -> deleteKeysBestEffort(courtId, keyList));
    }

    private void writeOccupiedSlotsBestEffort(
            Long courtId,
            List<Instant> slotStarts,
            Long ownerUserId,
            Instant holdExpiresAtUtc
    ) {
        long ttlSeconds = computeHoldTtlSeconds(holdExpiresAtUtc, clock.instant());
        if (ttlSeconds <= 0L) {
            return;
        }
        Duration ttl = Duration.ofSeconds(ttlSeconds);
        String ownerValue = ownerUserId.toString();
        try {
            for (Instant slotStart : slotStarts) {
                if (slotStart != null) {
                    redis.opsForValue().set(buildKey(courtId, slotStart), ownerValue, ttl);
                }
            }
        } catch (RuntimeException ex) {
            log.warn("写入 Redis 已占时间片标记失败（将由 MySQL 主键快检兜底），courtId={}，error={}",
                    courtId, ex.getClass().getSimpleName());
        }
    }

    private void deleteKeysBestEffort(Long courtId, List<String> keys) {
        try {
            redis.delete(keys);
        } catch (RuntimeException ex) {
            log.warn("清理 Redis 已占时间片标记失败（将由短 TTL 兜底过期），courtId={}，keyCount={}，error={}",
                    courtId, keys.size(), ex.getClass().getSimpleName());
        }
    }

    private long resolveTtlSeconds(String occupancyStatus, LocalDateTime holdExpiresAtUtc, Instant nowUtc) {
        if (OccupancyStatus.CONFIRMED.equals(occupancyStatus)) {
            return OCCUPIED_TTL_SECONDS;
        }
        if (holdExpiresAtUtc == null) {
            return 0L;
        }
        return computeHoldTtlSeconds(holdExpiresAtUtc.toInstant(ZoneOffset.UTC), nowUtc);
    }

    private long computeHoldTtlSeconds(Instant holdExpiresAtUtc, Instant nowUtc) {
        if (holdExpiresAtUtc == null) {
            return OCCUPIED_TTL_SECONDS;
        }
        long remainingSeconds = Duration.between(nowUtc, holdExpiresAtUtc).toSeconds();
        if (remainingSeconds <= 0L) {
            return 0L;
        }
        return Math.min(OCCUPIED_TTL_SECONDS, remainingSeconds);
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    }
            );
            return;
        }
        action.run();
    }

    private Long parseUserId(String raw) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String buildKey(Long courtId, Instant slotStart) {
        // 使用 {courtId} Hash Tag 确保同场地连续时间片的 MGET / DEL 在 Redis Cluster 下落在同一槽位
        return OCCUPIED_KEY_PREFIX + "{" + courtId + "}:" + slotStart.getEpochSecond();
    }

    public sealed interface OccupiedLookup
            permits OccupiedLookup.OccupiedByOther, OccupiedLookup.OccupiedBySelf, OccupiedLookup.Miss {

        record OccupiedByOther() implements OccupiedLookup {
        }

        record OccupiedBySelf() implements OccupiedLookup {
        }

        record Miss() implements OccupiedLookup {
        }

        static OccupiedLookup occupiedByOther() {
            return new OccupiedByOther();
        }

        static OccupiedLookup occupiedBySelf() {
            return new OccupiedBySelf();
        }

        static OccupiedLookup miss() {
            return new Miss();
        }
    }
}
