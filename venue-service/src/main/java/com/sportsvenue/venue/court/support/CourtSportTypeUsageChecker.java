package com.sportsvenue.venue.court.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.venue.court.entity.CourtEntity;
import com.sportsvenue.venue.court.mapper.CourtMapper;
import com.sportsvenue.venue.venue.support.VenueSportTypeUsageChecker;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 检查场馆待移除的运动类型是否仍被既有场地（含 ACTIVE 与 DISABLED）引用。
 */
@Component
public class CourtSportTypeUsageChecker implements VenueSportTypeUsageChecker {

    private final CourtMapper courtMapper;

    public CourtSportTypeUsageChecker(CourtMapper courtMapper) {
        this.courtMapper = courtMapper;
    }

    //返回仍被引用的运动类型子集
    @Override
    public Set<String> findUsedSportTypes(Long venueId, Set<String> candidateSportTypes) {
        if (candidateSportTypes == null || candidateSportTypes.isEmpty()) {
            return Set.of();
        }
        List<CourtEntity> courts = courtMapper.selectList(
                Wrappers.lambdaQuery(CourtEntity.class)
                        .select(CourtEntity::getSportType)
                        .eq(CourtEntity::getVenueId, venueId)
                        .in(CourtEntity::getSportType, candidateSportTypes)
        );
        return courts.stream()
                .map(CourtEntity::getSportType)
                .collect(Collectors.toSet());
    }
}
