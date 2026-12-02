package com.sportsvenue.order.outbox.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@TableName("message_outbox")
public class MessageOutboxEntity {

    @TableId(value = "event_id", type = IdType.INPUT)
    private String eventId;
    private String aggregateType;
    private String aggregateId;
    private String eventType;
    private Long aggregateVersion;
    private String payload;
    private LocalDateTime occurredAt;
    private LocalDateTime deliverAfter;
    private String publishStatus;
    private Integer attemptCount;
    private LocalDateTime nextAttemptAt;
    private String lastError;
    private LocalDateTime createdAt;
}
