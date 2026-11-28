package com.sportsvenue.venue.venue.support;

import java.util.Set;

/**
 * 场馆运动类型引用检查接口：用于编辑场馆移除运动类型时由下游（如场地模块）校验是否仍被占用，保持单向依赖。
 */
public interface VenueSportTypeUsageChecker {

    /**
     * 查询指定场馆下仍被引用的运动类型子集。
     */
    Set<String> findUsedSportTypes(Long venueId, Set<String> candidateSportTypes);
}
