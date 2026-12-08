package edu.cit.clyra;

import edu.cit.clyra.scheduling.SlotCalculator;
import edu.cit.clyra.scheduling.SlotCalculator.Range;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlotCalculatorTest {

    private static Range r(String a, String b) {
        return new Range(LocalTime.parse(a), LocalTime.parse(b));
    }

    @Test
    void cutsARangeIntoBackToBackSlots() {
        List<LocalTime> starts = SlotCalculator.slotStarts(List.of(r("09:00", "11:00")), 30);
        assertEquals(List.of(LocalTime.of(9, 0), LocalTime.of(9, 30), LocalTime.of(10, 0), LocalTime.of(10, 30)), starts);
    }

    @Test
    void aSlotMustFitCompletelyInsideTheRange() {
        // 09:00-10:00 with 45-minute slots -> only 09:00 (09:45 would end at 10:30)
        assertEquals(List.of(LocalTime.of(9, 0)), SlotCalculator.slotStarts(List.of(r("09:00", "10:00")), 45));
    }

    @Test
    void multipleRangesAreMergedAndSorted() {
        List<LocalTime> starts = SlotCalculator.slotStarts(List.of(r("13:00", "14:00"), r("09:00", "10:00")), 60);
        assertEquals(List.of(LocalTime.of(9, 0), LocalTime.of(13, 0)), starts);
    }

    @Test
    void noRangesMeansNoSlots() {
        assertTrue(SlotCalculator.slotStarts(List.of(), 30).isEmpty());
    }

    @Test
    void rangeEndingAtMidnightDoesNotLoopForever() {
        List<LocalTime> starts = SlotCalculator.slotStarts(List.of(r("23:00", "23:59")), 30);
        assertEquals(List.of(LocalTime.of(23, 0)), starts);
    }

    @Test
    void validatesOrderOverlapAndSlotLength() {
        assertNull(SlotCalculator.validateRanges(List.of(r("09:00", "12:00"), r("13:00", "17:00")), 30));
        assertNotNull(SlotCalculator.validateRanges(List.of(r("12:00", "09:00")), 30));          // end before start
        assertNotNull(SlotCalculator.validateRanges(List.of(r("09:00", "12:00"), r("11:00", "14:00")), 30)); // overlap
        assertNotNull(SlotCalculator.validateRanges(List.of(r("09:00", "09:20")), 30));          // shorter than a slot
        assertNotNull(SlotCalculator.validateRanges(List.of(r("09:00", "12:00")), 20));          // unsupported length
    }
}
