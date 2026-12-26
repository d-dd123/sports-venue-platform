package com.sportsvenue.booking.occupancy.support;

import com.sportsvenue.booking.config.BookingLockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * 基于 Redis + Lua 的多时间片原子前置锁：用于热点并发削峰，最终防超卖仍由 MySQL occupancy_slot 主键事务裁决。
 */
@Component
public class SlotRedisLockSupport {

    private static final Logger log = LoggerFactory.getLogger(SlotRedisLockSupport.class);
    private static final String LOCK_KEY_PREFIX = "booking:slot:lock:";
    private static final String USER_LOCK_KEY_PREFIX = "booking:user:lock:";

    private static final DefaultRedisScript<Long> ACQUIRE_SCRIPT =
            loadLongScript("redis/acquire_booking_slot_locks.lua");
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT =
            loadLongScript("redis/release_booking_slot_locks.lua");

    private final StringRedisTemplate redis;
    private final BookingLockProperties lockProperties;

    public SlotRedisLockSupport(
            StringRedisTemplate redis,
            BookingLockProperties lockProperties
    ) {
        this.redis = redis;
        this.lockProperties = lockProperties;
    }

    /**
     * 尝试原子锁定目标场地连续时间片；若 Redis 短暂不可用则降级放行由 MySQL 主键裁决。
     */
    public boolean tryLock(Long courtId, List<Instant> sortedSlotStarts, String lockToken) {
        if (sortedSlotStarts == null || sortedSlotStarts.isEmpty()) {
            return true;
        }
        List<String> keys = buildLockKeys(courtId, sortedSlotStarts);
        long ttlSeconds = Math.max(5L, lockProperties.getTtlSeconds());
        try {
            Long result = redis.execute(ACQUIRE_SCRIPT, keys, lockToken, String.valueOf(ttlSeconds));
            return result != null && result == 1L;
        } catch (DataAccessException ex) {
            log.warn("Redis 多片前置锁不可用，已降级由 MySQL occupancy_slot 主键裁决，courtId={}，error={}",
                    courtId, ex.getClass().getSimpleName());
            return true;
        }
    }

    /**
     * 释放当前请求持有的多片前置锁（按 token 校验防误删）。
     */
    public void unlock(Long courtId, List<Instant> sortedSlotStarts, String lockToken) {
        if (sortedSlotStarts == null || sortedSlotStarts.isEmpty()) {
            return;
        }
        List<String> keys = buildLockKeys(courtId, sortedSlotStarts);
        try {
            redis.execute(RELEASE_SCRIPT, keys, lockToken);
        } catch (DataAccessException ex) {
            log.warn("Redis 多片前置锁释放失败（将依赖短 TTL 自动失效），courtId={}，error={}",
                    courtId, ex.getClass().getSimpleName());
        }
    }

    /**
     * 尝试锁定当前用户并发预约入口，防止同一用户瞬间并发绕过“最多 1 笔活跃未支付预约”限制；
     * 若 Redis 短暂不可用则降级放行，由 MySQL active_unpaid_user_guard 唯一索引兜底。
     */
    public boolean tryLockUser(Long userId, String lockToken) {
        if (userId == null) {
            return true;
        }
        List<String> keys = List.of(buildUserLockKey(userId));
        long ttlSeconds = Math.max(5L, lockProperties.getTtlSeconds());
        try {
            Long result = redis.execute(ACQUIRE_SCRIPT, keys, lockToken, String.valueOf(ttlSeconds));
            return result != null && result == 1L;
        } catch (DataAccessException ex) {
            log.warn("Redis 用户预约互斥锁不可用，已降级由 MySQL 唯一守卫裁决，userId={}，error={}",
                    userId, ex.getClass().getSimpleName());
            return true;
        }
    }

    /**
     * 释放当前请求持有的用户预约互斥锁。
     */
    public void unlockUser(Long userId, String lockToken) {
        if (userId == null) {
            return;
        }
        List<String> keys = List.of(buildUserLockKey(userId));
        try {
            redis.execute(RELEASE_SCRIPT, keys, lockToken);
        } catch (DataAccessException ex) {
            log.warn("Redis 用户预约互斥锁释放失败（将依赖短 TTL 自动失效），userId={}，error={}",
                    userId, ex.getClass().getSimpleName());
        }
    }

    private List<String> buildLockKeys(Long courtId, List<Instant> sortedSlotStarts) {
        // 使用 {courtId} Hash Tag 确保同场地 1~4 个连续时间片在 Redis Cluster 下落在同一槽位，避免 CROSSSLOT
        return sortedSlotStarts.stream()
                .map(slotStart -> LOCK_KEY_PREFIX + "{" + courtId + "}:" + slotStart.getEpochSecond())
                .toList();
    }

    private String buildUserLockKey(Long userId) {
        return USER_LOCK_KEY_PREFIX + userId;
    }

    private static DefaultRedisScript<Long> loadLongScript(String classpathLocation) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(classpathLocation));
        script.setResultType(Long.class);
        return script;
    }
}
