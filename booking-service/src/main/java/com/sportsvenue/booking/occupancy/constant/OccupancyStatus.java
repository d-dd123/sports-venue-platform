package com.sportsvenue.booking.occupancy.constant;

/**
 * occupancy_slot.occupancy_status 时间片占用状态常量。
 * 取消预约或超时关闭后直接删除占用记录；不存在记录即代表该时间片空闲。
 */
public final class OccupancyStatus {

    public static final String HELD = "HELD";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String RELEASING = "RELEASING";

    private OccupancyStatus() {
    }
}
