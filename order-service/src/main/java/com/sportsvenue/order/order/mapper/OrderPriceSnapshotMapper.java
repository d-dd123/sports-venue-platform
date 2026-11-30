package com.sportsvenue.order.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.order.entity.OrderPriceSnapshotEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OrderPriceSnapshotMapper extends BaseMapper<OrderPriceSnapshotEntity> {

    @Select("""
            SELECT snapshot_id, order_id, booking_slot_id, court_id, slot_start_at_utc, unit_amount, created_at
            FROM order_price_snapshot
            WHERE order_id = #{orderId}
            ORDER BY slot_start_at_utc ASC, snapshot_id ASC
            """)
    List<OrderPriceSnapshotEntity> findByOrderIdOrderBySlotStart(@Param("orderId") Long orderId);
}
