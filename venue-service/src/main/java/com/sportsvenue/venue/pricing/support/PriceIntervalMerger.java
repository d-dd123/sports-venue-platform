package com.sportsvenue.venue.pricing.support;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 同维度分时价格区间裁剪拆分与相邻同价合并器（半开区间 [startTime, endTime)）。
 */
public final class PriceIntervalMerger {

    private PriceIntervalMerger() {
    }

    /**
     * 用新规则区间覆盖既有同维度价格区间：
     * 1) 对重叠旧区间进行左/右裁剪或中间拆分为两段；
     * 2) 按起点排序后，合并相邻且单价相同的连续区间。
     */
    public static List<TimePriceSegment> mergeWithOverride(
            List<TimePriceSegment> existing,
            TimePriceSegment incoming
    ) {
        List<TimePriceSegment> fragments = new ArrayList<>();
        for (TimePriceSegment seg : existing) {
            boolean noOverlap = !seg.startTime().isBefore(incoming.endTime())
                    || !seg.endTime().isAfter(incoming.startTime());
            if (noOverlap) {
                fragments.add(seg);
                continue;
            }
            if (seg.startTime().isBefore(incoming.startTime())) {
                fragments.add(new TimePriceSegment(seg.startTime(), incoming.startTime(), seg.amount()));
            }
            if (seg.endTime().isAfter(incoming.endTime())) {
                fragments.add(new TimePriceSegment(incoming.endTime(), seg.endTime(), seg.amount()));
            }
        }
        fragments.add(incoming);

        fragments.sort(Comparator.comparing(TimePriceSegment::startTime)
                .thenComparing(TimePriceSegment::endTime));

        List<TimePriceSegment> merged = new ArrayList<>(fragments.size());
        for (TimePriceSegment current : fragments) {
            if (merged.isEmpty()) {
                merged.add(current);
                continue;
            }
            TimePriceSegment prev = merged.get(merged.size() - 1);
            if (prev.endTime().equals(current.startTime())
                    && prev.amount().compareTo(current.amount()) == 0) {
                merged.set(
                        merged.size() - 1,
                        new TimePriceSegment(prev.startTime(), current.endTime(), prev.amount())
                );
            } else {
                merged.add(current);
            }
        }
        return List.copyOf(merged);
    }

    public record TimePriceSegment(LocalTime startTime, LocalTime endTime, BigDecimal amount) {
    }
}
