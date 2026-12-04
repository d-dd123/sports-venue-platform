package com.sportsvenue.order.refund.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.sportsvenue.order.refund.constant.RefundChannel;
import com.sportsvenue.order.refund.constant.RefundStatus;
import com.sportsvenue.order.refund.entity.RefundRecordEntity;
import com.sportsvenue.order.refund.mapper.RefundRecordMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * 退款记录写入服务：拥有 refund_record 表写权限，通过 successful_order_guard 保证每单至多一条成功退款记录。
 */
@Service
public class RefundRecordService {

    private static final DateTimeFormatter REFUND_NO_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC);

    private final RefundRecordMapper refundRecordMapper;

    public RefundRecordService(RefundRecordMapper refundRecordMapper) {
        this.refundRecordMapper = refundRecordMapper;
    }

    /**
     * 写入模拟原路全额退款成功记录：置 successful_order_guard = orderId，利用唯一约束防止重复退款。
     */
    public RefundRecordEntity recordSucceeded(
            Long orderId,
            Long bookingId,
            Long paymentId,
            String refundRequestKey,
            BigDecimal amount,
            String reason,
            LocalDateTime nowUtc
    ) {
        long refundId = IdWorker.getId();
        RefundRecordEntity record = new RefundRecordEntity();
        record.setRefundId(refundId);
        record.setRefundNo(buildRefundNo(nowUtc.toInstant(ZoneOffset.UTC), refundId));
        record.setOrderId(orderId);
        record.setBookingId(bookingId);
        record.setPaymentId(paymentId);
        record.setRefundRequestKey(refundRequestKey);
        record.setRefundChannel(RefundChannel.ORIGINAL_SIMULATED);
        record.setAmount(amount);
        record.setRefundStatus(RefundStatus.SUCCEEDED);
        record.setSuccessfulOrderGuard(orderId);
        record.setReason(reason);
        record.setRequestedAt(nowUtc);
        record.setCompletedAt(nowUtc);
        record.setFailureCode(null);
        record.setCreatedAt(nowUtc);
        refundRecordMapper.insert(record);
        return record;
    }

    /**
     * 写入失败的退款尝试记录（successful_order_guard 置空并记录 failureCode）。
     */
    public RefundRecordEntity recordFailure(
            Long orderId,
            Long bookingId,
            Long paymentId,
            String refundRequestKey,
            BigDecimal amount,
            String reason,
            String failureCode,
            LocalDateTime nowUtc
    ) {
        long refundId = IdWorker.getId();
        RefundRecordEntity record = new RefundRecordEntity();
        record.setRefundId(refundId);
        record.setRefundNo(buildRefundNo(nowUtc.toInstant(ZoneOffset.UTC), refundId));
        record.setOrderId(orderId);
        record.setBookingId(bookingId);
        record.setPaymentId(paymentId);
        record.setRefundRequestKey(refundRequestKey);
        record.setRefundChannel(RefundChannel.ORIGINAL_SIMULATED);
        record.setAmount(amount);
        record.setRefundStatus(RefundStatus.FAILED);
        record.setSuccessfulOrderGuard(null);
        record.setReason(reason);
        record.setRequestedAt(nowUtc);
        record.setCompletedAt(nowUtc);
        record.setFailureCode(failureCode);
        record.setCreatedAt(nowUtc);
        refundRecordMapper.insert(record);
        return record;
    }

    private String buildRefundNo(Instant nowUtc, long refundId) {
        long suffix = Math.floorMod(refundId, 1_000_000L);
        return "RFD" + REFUND_NO_TIME_FORMATTER.format(nowUtc) + String.format("%06d", suffix);
    }
}
