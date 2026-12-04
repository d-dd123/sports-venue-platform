package com.sportsvenue.venue.appeal.entity;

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
@TableName("governance_appeal")
public class GovernanceAppealEntity {

    @TableId(value = "appeal_id", type = IdType.ASSIGN_ID)
    private Long appealId;

    private String targetType;
    private Long targetId;
    private Long merchantId;
    private Long venueId;
    private Long submittedByUserId;
    private String appealStatus;
    private String reasonSnapshot;
    private String appealContent;
    private String contactName;
    private String contactPhone;
    private Long reviewedByUserId;
    private String reviewReason;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
