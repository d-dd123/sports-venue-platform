package com.sportsvenue.booking.occupancy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotRow;
import com.sportsvenue.booking.occupancy.entity.OccupancySlotEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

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

    /**
     * 仅删除处于 HELD 或 RELEASING 状态的占用行（绝不误删 CONFIRMED 正式占用）；无记录即空闲。
     */
    @Delete("""
            DELETE FROM occupancy_slot
            WHERE booking_id = #{bookingId}
              AND occupancy_status IN ('HELD', 'RELEASING')
            """)
    int deleteHeldOrReleasingByBookingId(@Param("bookingId") Long bookingId);

    /**
     * 仅在退款成功后释放整笔预约的所有时间片占用（含 CONFIRMED 正式占用），使场地重新开放预约。
     */
    @Delete("""
            DELETE FROM occupancy_slot
            WHERE booking_id = #{bookingId}
              AND occupancy_status IN ('CONFIRMED', 'HELD', 'RELEASING')
            """)
    int deleteAllByBookingIdAfterRefund(@Param("bookingId") Long bookingId);

    /**
     * 建单成功后同步对齐占用期望截止时间。
     */
    @Update("""
            UPDATE occupancy_slot
            SET hold_expires_at = #{holdExpiresAt},
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND occupancy_status = 'HELD'
            """)
    int updateHoldExpiresAtByBookingId(
            @Param("bookingId") Long bookingId,
            @Param("holdExpiresAt") LocalDateTime holdExpiresAt,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    /**
     * 将该预约下的 HELD 占片转为 CONFIRMED 正式占用。
     */
    @Update("""
            UPDATE occupancy_slot
            SET occupancy_status = 'CONFIRMED',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE booking_id = #{bookingId}
              AND occupancy_status = 'HELD'
            """)
    int confirmHeldSlotsByBookingId(
            @Param("bookingId") Long bookingId,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    /**
     * 统计该预约已确认的占片数量，用于校验全部时间片是否完整确认。
     */
    @Select("""
            SELECT COUNT(*)
            FROM occupancy_slot
            WHERE booking_id = #{bookingId}
              AND occupancy_status = 'CONFIRMED'
            """)
    int countConfirmedByBookingId(@Param("bookingId") Long bookingId);
}
