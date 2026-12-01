package com.sportsvenue.booking.booking.constant;

/**
 * 预约补偿任务状态常量，对应 booking_compensation_task.task_status。
 */
public final class CompensationTaskStatus {

    public static final String PENDING = "PENDING";
    public static final String RETRYING = "RETRYING";
    public static final String DONE = "DONE";
    public static final String DEAD = "DEAD";

    private CompensationTaskStatus() {
    }
}
