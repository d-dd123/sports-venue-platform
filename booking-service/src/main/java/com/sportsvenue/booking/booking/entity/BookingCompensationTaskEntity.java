package com.sportsvenue.booking.booking.entity;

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
@TableName("booking_compensation_task")
public class BookingCompensationTaskEntity {

    @TableId(value = "task_id", type = IdType.INPUT)
    private Long taskId;
    private Long bookingId;
    private Long orderId;
    private String taskType;
    private String sourceEventId;
    private String taskStatus;
    private Integer attemptCount;
    private LocalDateTime nextAttemptAt;
    private String lastErrorCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
