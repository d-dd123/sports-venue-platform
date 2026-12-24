package com.sportsvenue.order.outbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.outbox.entity.MessageOutboxEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface MessageOutboxMapper extends BaseMapper<MessageOutboxEntity> {

    @Select("""
            SELECT event_id, aggregate_type, aggregate_id, event_type, aggregate_version,
                   payload, occurred_at, deliver_after, publish_status,
                   attempt_count, next_attempt_at, last_error, created_at
            FROM message_outbox
            WHERE publish_status IN ('PENDING', 'RETRY')
              AND deliver_after <= #{nowUtc}
              AND next_attempt_at <= #{nowUtc}
            ORDER BY next_attempt_at ASC, created_at ASC
            LIMIT #{limit}
            FOR UPDATE SKIP LOCKED
            """)
    List<MessageOutboxEntity> findDueEventsForUpdateSkipLocked(
            @Param("nowUtc") LocalDateTime nowUtc,
            @Param("limit") int limit
    );

    @Update("""
            UPDATE message_outbox
            SET publish_status = 'SENDING',
                next_attempt_at = #{leaseUntilUtc}
            WHERE event_id = #{eventId}
              AND publish_status IN ('PENDING', 'RETRY')
              AND deliver_after <= #{nowUtc}
              AND next_attempt_at <= #{nowUtc}
            """)
    int claimForSending(
            @Param("eventId") String eventId,
            @Param("nowUtc") LocalDateTime nowUtc,
            @Param("leaseUntilUtc") LocalDateTime leaseUntilUtc
    );

    @Update("""
            UPDATE message_outbox
            SET publish_status = CASE
                    WHEN attempt_count + 1 >= #{maxAttempts} THEN 'DEAD'
                    ELSE 'RETRY'
                END,
                attempt_count = attempt_count + 1,
                last_error = 'SENDING_LEASE_EXPIRED'
            WHERE publish_status = 'SENDING'
              AND next_attempt_at <= #{nowUtc}
            """)
    int recoverStuckSending(
            @Param("nowUtc") LocalDateTime nowUtc,
            @Param("maxAttempts") int maxAttempts
    );

    @Update("""
            UPDATE message_outbox
            SET publish_status = 'SENT',
                attempt_count = #{attemptCount},
                last_error = NULL
            WHERE event_id = #{eventId}
              AND publish_status = 'SENDING'
              AND next_attempt_at = #{expectedLeaseUntilUtc}
            """)
    int markSent(
            @Param("eventId") String eventId,
            @Param("attemptCount") int attemptCount,
            @Param("expectedLeaseUntilUtc") LocalDateTime expectedLeaseUntilUtc
    );

    @Update("""
            UPDATE message_outbox
            SET publish_status = 'RETRY',
                attempt_count = #{attemptCount},
                next_attempt_at = #{nextAttemptAt},
                last_error = #{lastError}
            WHERE event_id = #{eventId}
              AND publish_status = 'SENDING'
              AND next_attempt_at = #{expectedLeaseUntilUtc}
            """)
    int markRetry(
            @Param("eventId") String eventId,
            @Param("attemptCount") int attemptCount,
            @Param("nextAttemptAt") LocalDateTime nextAttemptAt,
            @Param("lastError") String lastError,
            @Param("expectedLeaseUntilUtc") LocalDateTime expectedLeaseUntilUtc
    );

    @Update("""
            UPDATE message_outbox
            SET publish_status = 'DEAD',
                attempt_count = #{attemptCount},
                last_error = #{lastError}
            WHERE event_id = #{eventId}
              AND publish_status = 'SENDING'
              AND next_attempt_at = #{expectedLeaseUntilUtc}
            """)
    int markDead(
            @Param("eventId") String eventId,
            @Param("attemptCount") int attemptCount,
            @Param("lastError") String lastError,
            @Param("expectedLeaseUntilUtc") LocalDateTime expectedLeaseUntilUtc
    );
}
