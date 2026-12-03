package com.sportsvenue.booking.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.booking.entity.BookingEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface BookingMapper extends BaseMapper<BookingEntity> {

    @Select("""
            SELECT COUNT(*)
            FROM booking
            WHERE user_id = #{userId}
              AND booking_status IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT')
            """)
    int countActiveUnpaidByUserId(@Param("userId") Long userId);

    @Select("""
            SELECT booking_id, user_id, venue_id, court_id, merchant_id_snapshot,
                   venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, quoted_total_amount,
                   hold_expires_at, order_id, booking_status, created_at, updated_at, version
            FROM booking
            WHERE booking_id = #{bookingId}
            FOR UPDATE
            """)
    BookingEntity findByIdForUpdate(@Param("bookingId") Long bookingId);

    @Update("""
            UPDATE booking
            SET order_id = #{orderId},
                hold_expires_at = #{holdExpiresAt},
                booking_status = 'PENDING_PAYMENT',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status IN ('CREATING', 'ORDER_PENDING')
            """)
    int markPendingPayment(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("holdExpiresAt") LocalDateTime holdExpiresAt,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET booking_status = 'CREATE_FAILED',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status IN ('CREATING', 'ORDER_PENDING')
            """)
    int markCreateFailed(
            @Param("bookingId") Long bookingId,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET order_id = #{orderId},
                hold_expires_at = #{holdExpiresAt},
                booking_status = 'PENDING_PAYMENT',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status IN ('CREATING', 'ORDER_PENDING')
              AND version = #{expectedVersion}
            """)
    int markPendingPaymentByVersion(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("holdExpiresAt") LocalDateTime holdExpiresAt,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET order_id = COALESCE(order_id, #{orderId}),
                hold_expires_at = #{holdExpiresAt},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status = 'PENDING_PAYMENT'
              AND version = #{expectedVersion}
            """)
    int syncPendingPaymentHoldExpiresAt(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("holdExpiresAt") LocalDateTime holdExpiresAt,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET booking_status = 'CREATE_FAILED',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status IN ('CREATING', 'ORDER_PENDING')
              AND version = #{expectedVersion}
            """)
    int markCreateFailedByVersion(
            @Param("bookingId") Long bookingId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET order_id = COALESCE(order_id, #{orderId}),
                booking_status = 'CONFIRMING',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT')
              AND version = #{expectedVersion}
            """)
    int markConfirmingByVersion(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET order_id = COALESCE(order_id, #{orderId}),
                booking_status = 'CONFIRMED',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status = #{expectedStatus}
              AND booking_status IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT', 'CONFIRMING')
              AND version = #{expectedVersion}
            """)
    int markConfirmedByVersion(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("expectedStatus") String expectedStatus,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET order_id = COALESCE(order_id, #{orderId}),
                booking_status = #{targetStatus},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status = #{expectedStatus}
              AND booking_status IN ('CREATING', 'ORDER_PENDING', 'PENDING_PAYMENT', 'RELEASING')
              AND #{targetStatus} IN ('CANCELLED', 'EXPIRED')
              AND version = #{expectedVersion}
            """)
    int markClosedByVersion(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("targetStatus") String targetStatus,
            @Param("expectedStatus") String expectedStatus,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Select("""
            SELECT booking_id, user_id, venue_id, court_id, merchant_id_snapshot,
                   venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, quoted_total_amount,
                   hold_expires_at, order_id, booking_status, created_at, updated_at, version
            FROM booking
            WHERE booking_status = 'ORDER_PENDING'
              AND created_at <= #{cutoffUtc}
            ORDER BY created_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleOrderPending(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT booking_id, user_id, venue_id, court_id, merchant_id_snapshot,
                   venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, quoted_total_amount,
                   hold_expires_at, order_id, booking_status, created_at, updated_at, version
            FROM booking
            WHERE booking_status = 'PENDING_PAYMENT'
              AND hold_expires_at <= #{cutoffUtc}
            ORDER BY hold_expires_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStalePendingPayment(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT booking_id, user_id, venue_id, court_id, merchant_id_snapshot,
                   venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, quoted_total_amount,
                   hold_expires_at, order_id, booking_status, created_at, updated_at, version
            FROM booking
            WHERE booking_status = 'CONFIRMING'
              AND updated_at <= #{cutoffUtc}
            ORDER BY updated_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleConfirming(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT booking_id, user_id, venue_id, court_id, merchant_id_snapshot,
                   venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, quoted_total_amount,
                   hold_expires_at, order_id, booking_status, created_at, updated_at, version
            FROM booking
            WHERE booking_status = 'RELEASING'
              AND updated_at <= #{cutoffUtc}
            ORDER BY updated_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleReleasing(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );
}
