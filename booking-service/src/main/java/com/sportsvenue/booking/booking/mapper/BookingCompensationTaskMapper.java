package com.sportsvenue.booking.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.booking.entity.BookingCompensationTaskEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface BookingCompensationTaskMapper extends BaseMapper<BookingCompensationTaskEntity> {

    @Insert("""
            INSERT IGNORE INTO booking_compensation_task (
                task_id, booking_id, order_id, task_type, source_event_id,
                task_status, attempt_count, next_attempt_at, last_error_code,
                created_at, updated_at
            ) VALUES (
                #{taskId}, #{bookingId}, #{orderId}, #{taskType}, #{sourceEventId},
                #{taskStatus}, #{attemptCount}, #{nextAttemptAt}, #{lastErrorCode},
                #{createdAt}, #{updatedAt}
            )
            """)
    int insertIgnore(BookingCompensationTaskEntity task);

    @Select("""
            SELECT task_id, booking_id, order_id, task_type, source_event_id,
                   task_status, attempt_count, next_attempt_at, last_error_code,
                   created_at, updated_at
            FROM booking_compensation_task
            WHERE task_status IN ('PENDING', 'RETRYING')
              AND next_attempt_at <= #{nowUtc}
            ORDER BY next_attempt_at ASC, task_id ASC
            LIMIT #{limit}
            FOR UPDATE SKIP LOCKED
            """)
    List<BookingCompensationTaskEntity> findDueTasksForUpdateSkipLocked(
            @Param("nowUtc") LocalDateTime nowUtc,
            @Param("limit") int limit
    );

    @Update("""
            UPDATE booking_compensation_task
            SET task_status = 'RETRYING',
                next_attempt_at = #{leaseUntilUtc},
                updated_at = #{nowUtc}
            WHERE task_id = #{taskId}
              AND task_status IN ('PENDING', 'RETRYING')
              AND next_attempt_at <= #{nowUtc}
            """)
    int claimForExecution(
            @Param("taskId") Long taskId,
            @Param("nowUtc") LocalDateTime nowUtc,
            @Param("leaseUntilUtc") LocalDateTime leaseUntilUtc
    );

    @Update("""
            UPDATE booking_compensation_task
            SET task_status = 'DONE',
                order_id = COALESCE(order_id, #{orderId}),
                last_error_code = NULL,
                updated_at = #{updatedAt}
            WHERE task_id = #{taskId}
              AND task_status IN ('PENDING', 'RETRYING')
            """)
    int markDone(
            @Param("taskId") Long taskId,
            @Param("orderId") Long orderId,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking_compensation_task
            SET task_status = 'RETRYING',
                attempt_count = #{attemptCount},
                next_attempt_at = #{nextAttemptAt},
                last_error_code = #{lastErrorCode},
                updated_at = #{updatedAt}
            WHERE task_id = #{taskId}
              AND task_status IN ('PENDING', 'RETRYING')
              AND next_attempt_at = #{expectedLeaseUntilUtc}
            """)
    int markRetry(
            @Param("taskId") Long taskId,
            @Param("attemptCount") int attemptCount,
            @Param("nextAttemptAt") LocalDateTime nextAttemptAt,
            @Param("lastErrorCode") String lastErrorCode,
            @Param("updatedAt") LocalDateTime updatedAt,
            @Param("expectedLeaseUntilUtc") LocalDateTime expectedLeaseUntilUtc
    );

    @Update("""
            UPDATE booking_compensation_task
            SET task_status = 'DEAD',
                attempt_count = #{attemptCount},
                last_error_code = #{lastErrorCode},
                updated_at = #{updatedAt}
            WHERE task_id = #{taskId}
              AND task_status IN ('PENDING', 'RETRYING')
              AND next_attempt_at = #{expectedLeaseUntilUtc}
            """)
    int markDead(
            @Param("taskId") Long taskId,
            @Param("attemptCount") int attemptCount,
            @Param("lastErrorCode") String lastErrorCode,
            @Param("updatedAt") LocalDateTime updatedAt,
            @Param("expectedLeaseUntilUtc") LocalDateTime expectedLeaseUntilUtc
    );

    /**
     * 按状态统计未终结及死信补偿任务数量（PENDING/RETRYING/DEAD），用于基础运行监控指标。
     */
    @Select("""
            SELECT task_status AS status, COUNT(*) AS count
            FROM booking_compensation_task
            WHERE task_status IN ('PENDING', 'RETRYING', 'DEAD')
            GROUP BY task_status
            """)
    List<TaskStatusCount> countBacklogByStatus();

    record TaskStatusCount(String status, long count) {
    }
}
