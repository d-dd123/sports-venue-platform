package com.sportsvenue.booking.inbox.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("message_inbox")
public class MessageInboxEntity {

    private String consumerName;
    private String eventId;
    private String eventType;
    private String processStatus;
    private LocalDateTime receivedAt;
    private LocalDateTime processedAt;
    private String lastError;
}
