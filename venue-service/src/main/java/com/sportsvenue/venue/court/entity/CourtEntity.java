package com.sportsvenue.venue.court.entity;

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
@TableName("court")
public class CourtEntity {

    @TableId(value = "court_id", type = IdType.ASSIGN_ID)
    private Long courtId;

    private Long venueId;
    private String courtCode;
    private String sportType;
    private String courtStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
