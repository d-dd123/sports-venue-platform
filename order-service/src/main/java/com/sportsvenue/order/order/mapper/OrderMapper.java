package com.sportsvenue.order.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.order.entity.OrderEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OrderMapper extends BaseMapper<OrderEntity> {

    @Select("""
            SELECT order_id, order_no, booking_id, user_id, venue_id, court_id,
                   merchant_id_snapshot, venue_name_snapshot, court_code_snapshot, sport_type_snapshot,
                   business_date, venue_zone_id, slot_count, payment_deadline, total_amount,
                   order_status, close_reason, paid_at, closed_at, created_at,
                   updated_by_type, updated_by_id, updated_at, version
            FROM orders
            WHERE booking_id = #{bookingId}
            LIMIT 1
            """)
    OrderEntity findByBookingId(@Param("bookingId") Long bookingId);
}
