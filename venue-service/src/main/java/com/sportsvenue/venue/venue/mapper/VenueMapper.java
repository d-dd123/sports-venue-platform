package com.sportsvenue.venue.venue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sportsvenue.venue.venue.entity.VenueEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface VenueMapper extends BaseMapper<VenueEntity> {

    @Select("""
            SELECT venue_id, merchant_id, venue_name, description, contact_phone,
                   province, city, district, address, zone_id,
                   review_status, venue_status, status_reason, created_at, updated_at, version
            FROM venue
            WHERE venue_id = #{venueId}
            FOR UPDATE
            """)
    VenueEntity selectByIdForUpdate(@Param("venueId") Long venueId);

    @Select("""
            <script>
            SELECT v.venue_id, v.merchant_id, v.venue_name, v.description, v.contact_phone,
                   v.province, v.city, v.district, v.address, v.zone_id,
                   v.review_status, v.venue_status, v.created_at, v.updated_at, v.version
            FROM venue v
            INNER JOIN merchant m
                ON m.merchant_id = v.merchant_id
               AND m.merchant_status = 'ACTIVE'
            WHERE v.review_status = 'APPROVED'
              AND v.venue_status IN ('OPEN', 'PAUSED')
            <if test="sportType != null">
              AND EXISTS (
                  SELECT 1
                  FROM venue_sport_type vst
                  WHERE vst.venue_id = v.venue_id
                    AND vst.sport_type = #{sportType}
              )
            </if>
            <if test="cityPattern != null">
              AND v.city LIKE #{cityPattern} ESCAPE '!'
            </if>
            <if test="districtPattern != null">
              AND v.district LIKE #{districtPattern} ESCAPE '!'
            </if>
            <if test="keywordPattern != null">
              AND v.venue_name LIKE #{keywordPattern} ESCAPE '!'
            </if>
            ORDER BY CASE WHEN v.venue_status = 'OPEN' THEN 0 ELSE 1 END ASC,
                     v.created_at DESC,
                     v.venue_id DESC
            </script>
            """)
    Page<VenueEntity> selectPublicVenuesPage(
            Page<VenueEntity> page,
            @Param("sportType") String sportType,
            @Param("cityPattern") String cityPattern,
            @Param("districtPattern") String districtPattern,
            @Param("keywordPattern") String keywordPattern
    );
}
