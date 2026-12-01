package com.sportsvenue.booking.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.booking.entity.BookingSlotEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface BookingSlotMapper extends BaseMapper<BookingSlotEntity> {

    @Select("""
            SELECT booking_slot_id, booking_id, court_id, slot_start_at_utc, unit_amount, created_at
            FROM booking_slot
            WHERE booking_id = #{bookingId}
            ORDER BY slot_start_at_utc ASC, booking_slot_id ASC
            """)
    List<BookingSlotEntity> findByBookingIdOrderBySlotStart(@Param("bookingId") Long bookingId);
}
