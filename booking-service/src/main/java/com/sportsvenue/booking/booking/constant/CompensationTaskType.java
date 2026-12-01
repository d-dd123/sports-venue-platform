package com.sportsvenue.booking.booking.constant;

/**
 * 预约异步补偿任务类型常量，对应 booking_compensation_task.task_type。
 */
public final class CompensationTaskType {

    public static final String RELEASE_HOLD = "RELEASE_HOLD";
    public static final String CONFIRM_PAID = "CONFIRM_PAID";
    public static final String RELEASE_CLOSED = "RELEASE_CLOSED";

    private CompensationTaskType() {
    }
}
