package com.sportsvenue.venue.pricing.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.sportsvenue.venue.pricing.constant.PriceScope;
import com.sportsvenue.venue.pricing.entity.PriceRuleEntity;
import com.sportsvenue.venue.pricing.mapper.PriceRuleMapper;
import com.sportsvenue.venue.venue.support.VenueSportTypeUsageChecker;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 检查场馆待移除的运动类型是否仍被项目默认价格规则（SPORT_TYPE）引用。
 */
@Component
public class PriceRuleSportTypeUsageChecker implements VenueSportTypeUsageChecker {

    private final PriceRuleMapper priceRuleMapper;

    public PriceRuleSportTypeUsageChecker(PriceRuleMapper priceRuleMapper) {
        this.priceRuleMapper = priceRuleMapper;
    }

    @Override
    public Set<String> findUsedSportTypes(Long venueId, Set<String> candidateSportTypes) {
        if (candidateSportTypes == null || candidateSportTypes.isEmpty()) {
            return Set.of();
        }
        List<PriceRuleEntity> rules = priceRuleMapper.selectList(
                Wrappers.lambdaQuery(PriceRuleEntity.class)
                        .select(PriceRuleEntity::getSportType)
                        .eq(PriceRuleEntity::getVenueId, venueId)
                        .eq(PriceRuleEntity::getPriceScope, PriceScope.SPORT_TYPE)
                        .in(PriceRuleEntity::getSportType, candidateSportTypes)
        );
        return rules.stream()
                .map(PriceRuleEntity::getSportType)
                .collect(Collectors.toSet());
    }
}
