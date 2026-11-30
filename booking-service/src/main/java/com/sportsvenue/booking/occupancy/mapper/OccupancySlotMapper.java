package com.sportsvenue.booking.occupancy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotRow;
import com.sportsvenue.booking.occupancy.entity.OccupancySlotEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OccupancySlotMapper extends BaseMapper<OccupancySlotEntity> {

    /**
     * 批量查询指定场地集合在 UTC 时间区间 [startUtc, endUtc) 内处于占用中的时间片起点，避免逐片查库。
     */
    @Select("""
            <script>
            SELECT court_id, slot_start_at_utc
            FROM occupancy_slot
            WHERE occupancy_status IN ('HELD', 'CONFIRMED', 'RELEASING')
              AND slot_start_at_utc &gt;= #{startUtc}
              AND slot_start_at_utc &lt; #{endUtc}
              AND court_id IN
              <foreach collection="courtIds" item="courtId" open="(" separator="," close=")">
                #{courtId}
              </foreach>
            ORDER BY court_id ASC, slot_start_at_utc ASC
            </script>
            """)
    List<OccupiedSlotRow> findOccupiedSlotsByCourtsAndUtcRange(
            @Param("courtIds") List<Long> courtIds,
            @Param("startUtc") LocalDateTime startUtc,
            @Param("endUtc") LocalDateTime endUtc
    );
}
