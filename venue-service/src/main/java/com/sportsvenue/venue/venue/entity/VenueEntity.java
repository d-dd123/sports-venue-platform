package com.sportsvenue.venue.venue.entity;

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
@TableName("venue")
public class VenueEntity {

    @TableId(value = "venue_id", type = IdType.ASSIGN_ID)
    private Long venueId;

    private Long merchantId;
    private String venueName;
    private String description;
    private String contactPhone;
    private String province;
    private String city;
    private String district;
    private String address;
    private String zoneId;
    private String reviewStatus;
    private String venueStatus;
    private String statusReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
