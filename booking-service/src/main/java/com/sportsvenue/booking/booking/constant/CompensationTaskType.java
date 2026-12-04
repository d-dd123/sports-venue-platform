package com.sportsvenue.booking.booking.constant;

/**
 * 预约异步补偿任务类型常量，对应 booking_compensation_task.task_type。
 */
public final class CompensationTaskType {

    public static final String RECONCILE_ORDER_PENDING = "RECONCILE_ORDER_PENDING";
    public static final String RECONCILE_PENDING_PAYMENT = "RECONCILE_PENDING_PAYMENT";
    public static final String RECONCILE_CONFIRMING = "RECONCILE_CONFIRMING";
    public static final String RECONCILE_RELEASING = "RECONCILE_RELEASING";
    public static final String RECONCILE_CANCEL_PENDING = "RECONCILE_CANCEL_PENDING";

    private CompensationTaskType() {
    }

    /**
     * 按任务类型与预约 ID 生成确定性去重来源标识，保证同一预约在同一阶段去重、跨状态阶段可创建新任务。
     */
    public static String sourceEventId(String taskType, Long bookingId) {
        return taskType + ":" + bookingId;
    }
}
