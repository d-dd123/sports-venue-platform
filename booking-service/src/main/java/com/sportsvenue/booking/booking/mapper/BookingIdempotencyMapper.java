package com.sportsvenue.booking.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.booking.entity.BookingIdempotencyEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface BookingIdempotencyMapper extends BaseMapper<BookingIdempotencyEntity> {

    @Select("""
            SELECT user_id, idempotency_key, request_hash, booking_id, operation_status,
                   result_code, created_at, updated_at, version, expires_at
            FROM booking_idempotency
            WHERE user_id = #{userId}
              AND idempotency_key = #{idempotencyKey}
            LIMIT 1
            """)
    BookingIdempotencyEntity findByKey(
            @Param("userId") Long userId,
            @Param("idempotencyKey") String idempotencyKey
    );

    /**
     * 更新当前处于进行中（PROCESSING/COMPENSATING）的幂等记录状态，
     * 防止晚到的异步/回退写路径把已终态（SUCCEEDED/FAILED）的幂等行回写为 COMPENSATING。
     */
    @Update("""
            UPDATE booking_idempotency
            SET operation_status = #{operationStatus},
                result_code = #{resultCode},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE user_id = #{userId}
              AND idempotency_key = #{idempotencyKey}
              AND operation_status IN ('PROCESSING', 'COMPENSATING')
            """)
    int updateStatus(
            @Param("userId") Long userId,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("operationStatus") String operationStatus,
            @Param("resultCode") String resultCode,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    /**
     * 补偿与事件消费收敛该预约下仍处于 PROCESSING 或 COMPENSATING 的幂等记录，
     * 避免慢请求冲突、崩溃或清理失败导致幂等记录永久滞留 PROCESSING（命中 idx_booking_idem_booking_status）。
     */
    @Update("""
            UPDATE booking_idempotency
            SET operation_status = #{operationStatus},
                result_code = #{resultCode},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND operation_status IN ('PROCESSING', 'COMPENSATING')
            """)
    int updateCompensatingByBookingId(
            @Param("bookingId") Long bookingId,
            @Param("operationStatus") String operationStatus,
            @Param("resultCode") String resultCode,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    /**
     * 分批清理已过期的终态（SUCCEEDED/FAILED）预约幂等记录，严禁删除 PROCESSING 或 COMPENSATING 记录。
     */
    @Delete("""
            DELETE FROM booking_idempotency
            WHERE operation_status IN ('SUCCEEDED', 'FAILED')
              AND expires_at < #{cutoffUtc}
            LIMIT #{batchSize}
            """)
    int deleteExpiredTerminalBatch(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("batchSize") int batchSize
    );
}
