package com.sportsvenue.order.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PaymentRecordMapper extends BaseMapper<PaymentRecordEntity> {

    @Select("""
            SELECT payment_id, order_id, payment_request_key, amount, payment_status,
                   successful_order_guard, requested_at, completed_at, failure_code, created_at
            FROM payment_record
            WHERE order_id = #{orderId}
            ORDER BY requested_at ASC, payment_id ASC
            """)
    List<PaymentRecordEntity> findByOrderIdOrderByRequestedAt(@Param("orderId") Long orderId);

    @Select("""
            SELECT payment_id, order_id, payment_request_key, amount, payment_status,
                   successful_order_guard, requested_at, completed_at, failure_code, created_at
            FROM payment_record
            WHERE order_id = #{orderId}
              AND payment_request_key = #{paymentRequestKey}
            LIMIT 1
            """)
    PaymentRecordEntity findByOrderIdAndRequestKey(
            @Param("orderId") Long orderId,
            @Param("paymentRequestKey") String paymentRequestKey
    );

    @Select("""
            SELECT payment_id, order_id, payment_request_key, amount, payment_status,
                   successful_order_guard, requested_at, completed_at, failure_code, created_at
            FROM payment_record
            WHERE order_id = #{orderId}
              AND payment_status = 'SUCCEEDED'
            LIMIT 1
            """)
    PaymentRecordEntity findSucceededByOrderId(@Param("orderId") Long orderId);
}
