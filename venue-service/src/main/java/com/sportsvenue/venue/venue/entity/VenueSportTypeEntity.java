package com.sportsvenue.venue.venue.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@TableName("venue_sport_type")
public class VenueSportTypeEntity {

    private Long venueId;
    private String sportType;
}
