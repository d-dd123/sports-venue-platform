package com.sportsvenue.order.payment.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.sportsvenue.order.payment.constant.PaymentStatus;
import com.sportsvenue.order.payment.entity.PaymentRecordEntity;
import com.sportsvenue.order.payment.mapper.PaymentRecordMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付尝试留痕写入服务：拥有 payment_record 表写权限，确保成功/失败约束与数据库 CHECK/UNIQUE 一致。
 */
@Service
public class PaymentRecordService {

    private final PaymentRecordMapper paymentRecordMapper;

    public PaymentRecordService(PaymentRecordMapper paymentRecordMapper) {
        this.paymentRecordMapper = paymentRecordMapper;
    }

    /**
     * 写入成功支付留痕：置 successful_order_guard = orderId，利用唯一索引防止同一订单出现多条成功记录。
     */
    public PaymentRecordEntity recordSucceeded(
            Long orderId,
            String paymentRequestKey,
            BigDecimal amount,
            LocalDateTime nowUtc
    ) {
        PaymentRecordEntity record = new PaymentRecordEntity();
        record.setPaymentId(IdWorker.getId());
        record.setOrderId(orderId);
        record.setPaymentRequestKey(paymentRequestKey);
        record.setAmount(amount);
        record.setPaymentStatus(PaymentStatus.SUCCEEDED);
        record.setSuccessfulOrderGuard(orderId);
        record.setRequestedAt(nowUtc);
        record.setCompletedAt(nowUtc);
        record.setFailureCode(null);
        record.setCreatedAt(nowUtc);
        paymentRecordMapper.insert(record);
        return record;
    }

    /**
     * 写入被拒绝或迟到的支付尝试留痕（REJECTED / LATE）：successful_order_guard 置空并记录 failureCode。
     */
    public PaymentRecordEntity recordFailure(
            Long orderId,
            String paymentRequestKey,
            BigDecimal amount,
            String paymentStatus,
            String failureCode,
            LocalDateTime nowUtc
    ) {
        PaymentRecordEntity record = new PaymentRecordEntity();
        record.setPaymentId(IdWorker.getId());
        record.setOrderId(orderId);
        record.setPaymentRequestKey(paymentRequestKey);
        record.setAmount(amount);
        record.setPaymentStatus(paymentStatus);
        record.setSuccessfulOrderGuard(null);
        record.setRequestedAt(nowUtc);
        record.setCompletedAt(nowUtc);
        record.setFailureCode(failureCode);
        record.setCreatedAt(nowUtc);
        paymentRecordMapper.insert(record);
        return record;
    }
}
