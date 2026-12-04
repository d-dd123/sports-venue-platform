package com.sportsvenue.venue.appeal.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.venue.appeal.entity.GovernanceAppealEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface GovernanceAppealMapper extends BaseMapper<GovernanceAppealEntity> {

    @Select("""
            SELECT appeal_id, target_type, target_id, merchant_id, venue_id,
                   submitted_by_user_id, appeal_status, reason_snapshot, appeal_content,
                   contact_name, contact_phone, reviewed_by_user_id, review_reason,
                   reviewed_at, created_at, updated_at, version
            FROM governance_appeal
            WHERE appeal_id = #{appealId}
            FOR UPDATE
            """)
    GovernanceAppealEntity selectByIdForUpdate(@Param("appealId") Long appealId);
}
