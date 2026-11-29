package com.sportsvenue.venue.pricing.support;

import com.sportsvenue.venue.pricing.support.PriceIntervalMerger.TimePriceSegment;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PriceIntervalMergerTest {

    private static TimePriceSegment seg(int startHour, int endHour, String amount) {
        return new TimePriceSegment(LocalTime.of(startHour, 0), LocalTime.of(endHour, 0), new BigDecimal(amount));
    }

    @Test
    void shouldSplitExistingIntervalWhenIncomingIsStrictlyInside() {
        List<TimePriceSegment> existing = List.of(seg(8, 22, "60.00"));
        List<TimePriceSegment> result = PriceIntervalMerger.mergeWithOverride(existing, seg(12, 14, "40.00"));

        assertEquals(
                List.of(seg(8, 12, "60.00"), seg(12, 14, "40.00"), seg(14, 22, "60.00")),
                result
        );
    }

    @Test
    void shouldTrimLeftAndRightOverlappingIntervals() {
        List<TimePriceSegment> existing = List.of(seg(8, 12, "60.00"), seg(16, 20, "80.00"));
        List<TimePriceSegment> result = PriceIntervalMerger.mergeWithOverride(existing, seg(10, 18, "50.00"));

        assertEquals(
                List.of(seg(8, 10, "60.00"), seg(10, 18, "50.00"), seg(18, 20, "80.00")),
                result
        );
    }

    @Test
    void shouldReplaceFullyCoveredIntervalsAndMergeAdjacentSamePrice() {
        List<TimePriceSegment> existing = List.of(
                seg(8, 12, "60.00"),
                seg(12, 14, "40.00"),
                seg(14, 22, "60.00")
        );
        List<TimePriceSegment> result = PriceIntervalMerger.mergeWithOverride(existing, seg(12, 14, "60.00"));

        assertEquals(List.of(seg(8, 22, "60.00")), result);
    }

    @Test
    void shouldKeepDisjointIntervalsUntouched() {
        List<TimePriceSegment> existing = List.of(seg(8, 12, "60.00"));
        List<TimePriceSegment> result = PriceIntervalMerger.mergeWithOverride(existing, seg(14, 18, "80.00"));

        assertEquals(List.of(seg(8, 12, "60.00"), seg(14, 18, "80.00")), result);
    }
}
