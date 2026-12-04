package com.sportsvenue.order.refund.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.refund.entity.RefundRecordEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RefundRecordMapper extends BaseMapper<RefundRecordEntity> {

    @Select("""
            SELECT refund_id, refund_no, order_id, booking_id, payment_id,
                   refund_request_key, refund_channel, amount, refund_status,
                   successful_order_guard, reason, requested_at, completed_at,
                   failure_code, created_at
            FROM refund_record
            WHERE order_id = #{orderId}
            ORDER BY requested_at ASC, refund_id ASC
            """)
    List<RefundRecordEntity> findByOrderIdOrderByRequestedAt(@Param("orderId") Long orderId);

    @Select("""
            SELECT refund_id, refund_no, order_id, booking_id, payment_id,
                   refund_request_key, refund_channel, amount, refund_status,
                   successful_order_guard, reason, requested_at, completed_at,
                   failure_code, created_at
            FROM refund_record
            WHERE order_id = #{orderId}
              AND refund_request_key = #{refundRequestKey}
            LIMIT 1
            """)
    RefundRecordEntity findByOrderIdAndRequestKey(
            @Param("orderId") Long orderId,
            @Param("refundRequestKey") String refundRequestKey
    );

    @Select("""
            SELECT refund_id, refund_no, order_id, booking_id, payment_id,
                   refund_request_key, refund_channel, amount, refund_status,
                   successful_order_guard, reason, requested_at, completed_at,
                   failure_code, created_at
            FROM refund_record
            WHERE order_id = #{orderId}
              AND refund_status = 'SUCCEEDED'
            LIMIT 1
            """)
    RefundRecordEntity findSucceededByOrderId(@Param("orderId") Long orderId);
}
