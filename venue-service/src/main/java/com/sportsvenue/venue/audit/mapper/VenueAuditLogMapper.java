package com.sportsvenue.venue.audit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sportsvenue.venue.audit.entity.VenueAuditLogEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface VenueAuditLogMapper extends BaseMapper<VenueAuditLogEntity> {
}
