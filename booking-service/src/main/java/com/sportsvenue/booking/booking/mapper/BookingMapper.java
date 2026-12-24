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
            SELECT COUNT(1)
            FROM booking
            WHERE active_unpaid_user_guard = #{userId}
            """)
    int countActiveUnpaidByUserId(@Param("userId") Long userId);

    @Select("""
            SELECT booking_id, user_id, venue_id, court_id, merchant_id_snapshot,
                   venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, quoted_total_amount,
                   hold_expires_at, cancel_deadline_at, order_id, booking_status, created_at, updated_at, version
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

    @Update("""
            UPDATE booking
            SET cancel_deadline_at = COALESCE(cancel_deadline_at, #{cancelDeadlineAt}),
                booking_status = 'CANCEL_PENDING',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status = 'CONFIRMED'
              AND version = #{expectedVersion}
            """)
    int markCancelPendingByVersion(
            @Param("bookingId") Long bookingId,
            @Param("cancelDeadlineAt") LocalDateTime cancelDeadlineAt,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET booking_status = 'CONFIRMED',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status = 'CANCEL_PENDING'
              AND version = #{expectedVersion}
            """)
    int revertCancelPendingToConfirmedByVersion(
            @Param("bookingId") Long bookingId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Update("""
            UPDATE booking
            SET order_id = COALESCE(order_id, #{orderId}),
                booking_status = 'CANCELLED',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND booking_status = #{expectedStatus}
              AND booking_status IN ('CANCEL_PENDING', 'CONFIRMED')
              AND version = #{expectedVersion}
            """)
    int markCancelledByRefundVersion(
            @Param("bookingId") Long bookingId,
            @Param("orderId") Long orderId,
            @Param("expectedStatus") String expectedStatus,
            @Param("expectedVersion") Long expectedVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Select("""
            SELECT b.booking_id, b.user_id, b.venue_id, b.court_id, b.merchant_id_snapshot,
                   b.venue_name_snapshot, b.court_code_snapshot, b.sport_type_snapshot,
                   b.business_date, b.venue_zone_id, b.slot_count, b.quoted_total_amount,
                   b.hold_expires_at, b.cancel_deadline_at, b.order_id, b.booking_status,
                   b.created_at, b.updated_at, b.version
            FROM booking b
            WHERE b.booking_status = 'ORDER_PENDING'
              AND b.updated_at <= #{cutoffUtc}
              AND NOT EXISTS (
                  SELECT 1
                  FROM booking_compensation_task t
                  WHERE t.task_type = 'RECONCILE_ORDER_PENDING'
                    AND t.booking_id = b.booking_id
                    AND t.source_event_id = CONCAT('RECONCILE_ORDER_PENDING:', b.booking_id)
              )
            ORDER BY b.updated_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleOrderPending(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT b.booking_id, b.user_id, b.venue_id, b.court_id, b.merchant_id_snapshot,
                   b.venue_name_snapshot, b.court_code_snapshot, b.sport_type_snapshot,
                   b.business_date, b.venue_zone_id, b.slot_count, b.quoted_total_amount,
                   b.hold_expires_at, b.cancel_deadline_at, b.order_id, b.booking_status,
                   b.created_at, b.updated_at, b.version
            FROM booking b
            WHERE b.booking_status = 'PENDING_PAYMENT'
              AND b.hold_expires_at <= #{cutoffUtc}
              AND NOT EXISTS (
                  SELECT 1
                  FROM booking_compensation_task t
                  WHERE t.task_type = 'RECONCILE_PENDING_PAYMENT'
                    AND t.booking_id = b.booking_id
                    AND t.source_event_id = CONCAT('RECONCILE_PENDING_PAYMENT:', b.booking_id)
              )
            ORDER BY b.hold_expires_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStalePendingPayment(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT b.booking_id, b.user_id, b.venue_id, b.court_id, b.merchant_id_snapshot,
                   b.venue_name_snapshot, b.court_code_snapshot, b.sport_type_snapshot,
                   b.business_date, b.venue_zone_id, b.slot_count, b.quoted_total_amount,
                   b.hold_expires_at, b.cancel_deadline_at, b.order_id, b.booking_status,
                   b.created_at, b.updated_at, b.version
            FROM booking b
            WHERE b.booking_status = 'CONFIRMING'
              AND b.updated_at <= #{cutoffUtc}
              AND NOT EXISTS (
                  SELECT 1
                  FROM booking_compensation_task t
                  WHERE t.task_type = 'RECONCILE_CONFIRMING'
                    AND t.booking_id = b.booking_id
                    AND t.source_event_id = CONCAT('RECONCILE_CONFIRMING:', b.booking_id)
              )
            ORDER BY b.updated_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleConfirming(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT b.booking_id, b.user_id, b.venue_id, b.court_id, b.merchant_id_snapshot,
                   b.venue_name_snapshot, b.court_code_snapshot, b.sport_type_snapshot,
                   b.business_date, b.venue_zone_id, b.slot_count, b.quoted_total_amount,
                   b.hold_expires_at, b.cancel_deadline_at, b.order_id, b.booking_status,
                   b.created_at, b.updated_at, b.version
            FROM booking b
            WHERE b.booking_status = 'RELEASING'
              AND b.updated_at <= #{cutoffUtc}
              AND NOT EXISTS (
                  SELECT 1
                  FROM booking_compensation_task t
                  WHERE t.task_type = 'RECONCILE_RELEASING'
                    AND t.booking_id = b.booking_id
                    AND t.source_event_id = CONCAT('RECONCILE_RELEASING:', b.booking_id)
              )
            ORDER BY b.updated_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleReleasing(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );

    @Select("""
            SELECT b.booking_id, b.user_id, b.venue_id, b.court_id, b.merchant_id_snapshot,
                   b.venue_name_snapshot, b.court_code_snapshot, b.sport_type_snapshot,
                   b.business_date, b.venue_zone_id, b.slot_count, b.quoted_total_amount,
                   b.hold_expires_at, b.cancel_deadline_at, b.order_id, b.booking_status,
                   b.created_at, b.updated_at, b.version
            FROM booking b
            WHERE b.booking_status = 'CANCEL_PENDING'
              AND b.updated_at <= #{cutoffUtc}
              AND NOT EXISTS (
                  SELECT 1
                  FROM booking_compensation_task t
                  WHERE t.task_type = 'RECONCILE_CANCEL_PENDING'
                    AND t.booking_id = b.booking_id
                    AND t.source_event_id = CONCAT('RECONCILE_CANCEL_PENDING:', b.booking_id, ':v', b.version)
              )
            ORDER BY b.updated_at ASC
            LIMIT #{limit}
            """)
    List<BookingEntity> findStaleCancelPending(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("limit") int limit
    );
}
