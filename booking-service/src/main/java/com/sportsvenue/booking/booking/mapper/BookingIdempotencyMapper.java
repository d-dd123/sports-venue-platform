package com.sportsvenue.booking.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.booking.entity.BookingIdempotencyEntity;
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

    @Update("""
            UPDATE booking_idempotency
            SET operation_status = #{operationStatus},
                result_code = #{resultCode},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE user_id = #{userId}
              AND idempotency_key = #{idempotencyKey}
            """)
    int updateStatus(
            @Param("userId") Long userId,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("operationStatus") String operationStatus,
            @Param("resultCode") String resultCode,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking_idempotency
            SET operation_status = #{operationStatus},
                result_code = #{resultCode},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND operation_status = 'COMPENSATING'
            """)
    int updateCompensatingByBookingId(
            @Param("bookingId") Long bookingId,
            @Param("operationStatus") String operationStatus,
            @Param("resultCode") String resultCode,
            @Param("updatedAt") LocalDateTime updatedAt
    );
}
