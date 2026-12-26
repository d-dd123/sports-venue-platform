package com.sportsvenue.booking.occupancy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.booking.occupancy.dto.OccupiedSlotOwnerRow;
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
     * 主键点查目标场地的指定连续时间片是否已被占用，并联查 booking 获取占座用户，用于锁前快速过滤与短缓存回填。
     */
    @Select("""
            <script>
            SELECT o.court_id, o.slot_start_at_utc, b.user_id AS owner_user_id, o.occupancy_status, o.hold_expires_at
            FROM occupancy_slot o
            INNER JOIN booking b ON b.booking_id = o.booking_id
            WHERE o.court_id = #{courtId}
              AND o.slot_start_at_utc IN
              <foreach collection="slotStarts" item="slotStart" open="(" separator="," close=")">
                #{slotStart}
              </foreach>
            </script>
            """)
    List<OccupiedSlotOwnerRow> findOccupiedSlotOwners(
            @Param("courtId") Long courtId,
            @Param("slotStarts") List<LocalDateTime> slotStarts
    );

    /**
     * 按预约 ID 查出当前占用的时间片起点列表（命中 idx_occupancy_booking_status），用于在删除占片后清理已占缓存。
     */
    @Select("""
            SELECT slot_start_at_utc
            FROM occupancy_slot
            WHERE booking_id = #{bookingId}
            """)
    List<LocalDateTime> findSlotStartsByBookingId(@Param("bookingId") Long bookingId);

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
