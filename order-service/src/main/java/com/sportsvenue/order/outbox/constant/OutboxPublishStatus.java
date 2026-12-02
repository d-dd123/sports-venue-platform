package com.sportsvenue.order.outbox.constant;

/**
 * 发件箱消息投递状态常量，对应 message_outbox.publish_status。
 */
public final class OutboxPublishStatus {

    public static final String PENDING = "PENDING";
    public static final String SENDING = "SENDING";
    public static final String SENT = "SENT";
    public static final String RETRY = "RETRY";
    public static final String DEAD = "DEAD";

    private OutboxPublishStatus() {
    }
}
