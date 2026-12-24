package com.sportsvenue.order.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.order.entity.OrderEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderMapper extends BaseMapper<OrderEntity> {

    @Select("""
            SELECT order_id, order_no, booking_id, user_id, venue_id, court_id,
                   merchant_id_snapshot, venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, payment_deadline, total_amount,
                   order_status, refund_status, refunded_amount, close_reason,
                   paid_at, refunded_at, closed_at, created_at,
                   updated_by_type, updated_by_id, updated_at, version
            FROM orders
            WHERE booking_id = #{bookingId}
            LIMIT 1
            """)
    OrderEntity findByBookingId(@Param("bookingId") Long bookingId);

    @Select("""
            SELECT order_id, order_no, booking_id, user_id, venue_id, court_id,
                   merchant_id_snapshot, venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, payment_deadline, total_amount,
                   order_status, refund_status, refunded_amount, close_reason,
                   paid_at, refunded_at, closed_at, created_at,
                   updated_by_type, updated_by_id, updated_at, version
            FROM orders
            WHERE order_id = #{orderId}
            FOR UPDATE
            """)
    OrderEntity findByIdForUpdate(@Param("orderId") Long orderId);

    @Update("""
            UPDATE orders
            SET order_status = 'PAID',
                close_reason = NULL,
                paid_at = #{paidAtUtc},
                closed_at = NULL,
                updated_by_type = 'USER',
                updated_by_id = #{userId},
                updated_at = #{paidAtUtc},
                version = version + 1
            WHERE order_id = #{orderId}
              AND order_status = 'PENDING_PAYMENT'
              AND version = #{expectedVersion}
            """)
    int markPaid(
            @Param("orderId") Long orderId,
            @Param("userId") Long userId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("paidAtUtc") LocalDateTime paidAtUtc
    );

    @Update("""
            UPDATE orders
            SET order_status = 'CLOSED',
                close_reason = 'TIMEOUT',
                closed_at = #{closedAtUtc},
                updated_by_type = 'SYSTEM',
                updated_by_id = NULL,
                updated_at = #{closedAtUtc},
                version = version + 1
            WHERE order_id = #{orderId}
              AND order_status = 'PENDING_PAYMENT'
              AND version = #{expectedVersion}
            """)
    int markClosedByTimeout(
            @Param("orderId") Long orderId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("closedAtUtc") LocalDateTime closedAtUtc
    );

    @Update("""
            UPDATE orders
            SET order_status = 'CLOSED',
                close_reason = 'USER_CANCEL',
                closed_at = #{closedAtUtc},
                updated_by_type = 'USER',
                updated_by_id = #{userId},
                updated_at = #{closedAtUtc},
                version = version + 1
            WHERE order_id = #{orderId}
              AND order_status = 'PENDING_PAYMENT'
              AND version = #{expectedVersion}
            """)
    int markClosedByUserCancel(
            @Param("orderId") Long orderId,
            @Param("userId") Long userId,
            @Param("expectedVersion") Long expectedVersion,
            @Param("closedAtUtc") LocalDateTime closedAtUtc
    );

    @Update("""
            UPDATE orders
            SET refund_status = 'REFUNDED',
                refunded_amount = #{refundedAmount},
                refunded_at = #{refundedAtUtc},
                updated_by_type = 'USER',
                updated_by_id = #{userId},
                updated_at = #{refundedAtUtc},
                version = version + 1
            WHERE order_id = #{orderId}
              AND order_status = 'PAID'
              AND refund_status = 'NONE'
              AND version = #{expectedVersion}
            """)
    int markRefunded(
            @Param("orderId") Long orderId,
            @Param("userId") Long userId,
            @Param("refundedAmount") BigDecimal refundedAmount,
            @Param("expectedVersion") Long expectedVersion,
            @Param("refundedAtUtc") LocalDateTime refundedAtUtc
    );

    @Select("""
            SELECT order_id, order_no, booking_id, user_id, venue_id, court_id,
                   merchant_id_snapshot, venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, payment_deadline, total_amount,
                   order_status, refund_status, refunded_amount, close_reason,
                   paid_at, refunded_at, closed_at, created_at,
                   updated_by_type, updated_by_id, updated_at, version
            FROM orders
            WHERE order_status = 'PENDING_PAYMENT'
              AND payment_deadline <= #{nowUtc}
            ORDER BY payment_deadline ASC, order_id ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """)
    OrderEntity findNextExpiredPendingOrderForUpdateSkipLocked(@Param("nowUtc") LocalDateTime nowUtc);
}
