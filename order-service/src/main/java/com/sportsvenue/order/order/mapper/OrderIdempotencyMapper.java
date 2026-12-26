package com.sportsvenue.order.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.order.order.entity.OrderIdempotencyEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface OrderIdempotencyMapper extends BaseMapper<OrderIdempotencyEntity> {

    @Select("""
            SELECT scope_type, scope_id, idempotency_key, request_hash, operation_status,
                   result_ref_id, created_at, updated_at, expires_at
            FROM order_idempotency
            WHERE scope_type = #{scopeType}
              AND scope_id = #{scopeId}
              AND idempotency_key = #{idempotencyKey}
            LIMIT 1
            """)
    OrderIdempotencyEntity findByKey(
            @Param("scopeType") String scopeType,
            @Param("scopeId") Long scopeId,
            @Param("idempotencyKey") String idempotencyKey
    );

    @Update("""
            UPDATE order_idempotency
            SET operation_status = #{operationStatus},
                result_ref_id = #{resultRefId},
                updated_at = #{updatedAt}
            WHERE scope_type = #{scopeType}
              AND scope_id = #{scopeId}
              AND idempotency_key = #{idempotencyKey}
            """)
    int updateStatusAndResult(
            @Param("scopeType") String scopeType,
            @Param("scopeId") Long scopeId,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("operationStatus") String operationStatus,
            @Param("resultRefId") Long resultRefId,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    /**
     * 分批清理已过期的终态（SUCCEEDED/FAILED）订单幂等记录，严禁删除 PROCESSING 记录。
     */
    @Delete("""
            DELETE FROM order_idempotency
            WHERE operation_status IN ('SUCCEEDED', 'FAILED')
              AND expires_at < #{cutoffUtc}
            LIMIT #{batchSize}
            """)
    int deleteExpiredTerminalBatch(
            @Param("cutoffUtc") LocalDateTime cutoffUtc,
            @Param("batchSize") int batchSize
    );
}
