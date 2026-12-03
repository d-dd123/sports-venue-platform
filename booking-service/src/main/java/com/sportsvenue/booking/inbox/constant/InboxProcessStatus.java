package com.sportsvenue.booking.inbox.constant;

/**
 * 收件箱消息处理状态常量，对应 message_inbox.process_status。
 */
public final class InboxProcessStatus {

    public static final String PROCESSING = "PROCESSING";
    public static final String DONE = "DONE";
    public static final String RETRY = "RETRY";

    private InboxProcessStatus() {
    }
}
