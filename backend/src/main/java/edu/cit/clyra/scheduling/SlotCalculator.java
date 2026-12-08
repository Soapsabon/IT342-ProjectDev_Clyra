package edu.cit.clyra.scheduling;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure scheduling rules (no Spring/Firebase), so they can be tested in isolation.
 * A doctor's availability is a list of time ranges per weekday; each range is cut into
 * back-to-back slots of {@code slotMinutes}. Only slots that fit completely inside a range exist.
 */
public final class SlotCalculator {

    public record Range(LocalTime start, LocalTime end) {
    }

    public static final List<Integer> ALLOWED_SLOT_MINUTES = List.of(15, 30, 45, 60);

    private SlotCalculator() {
    }

    /** Start times of every slot that fits in the given ranges, sorted ascending, without duplicates. */
    public static List<LocalTime> slotStarts(List<Range> ranges, int slotMinutes) {
        List<LocalTime> result = new ArrayList<>();
        for (Range r : ranges) {
            LocalTime cursor = r.start();
            while (!cursor.plusMinutes(slotMinutes).isAfter(r.end())
                    && cursor.plusMinutes(slotMinutes).isAfter(cursor)) { // 2nd check stops wrap-around past midnight
                if (!result.contains(cursor)) {
                    result.add(cursor);
                }
                cursor = cursor.plusMinutes(slotMinutes);
            }
        }
        result.sort(Comparator.naturalOrder());
        return result;
    }

    /** Returns an error message, or null when the ranges are valid (start &lt; end, no overlaps). */
    public static String validateRanges(List<Range> ranges, int slotMinutes) {
        if (!ALLOWED_SLOT_MINUTES.contains(slotMinutes)) {
            return "Slot length must be 15, 30, 45 or 60 minutes.";
        }
        List<Range> sorted = new ArrayList<>(ranges);
        sorted.sort(Comparator.comparing(Range::start));
        for (int i = 0; i < sorted.size(); i++) {
            Range r = sorted.get(i);
            if (!r.start().isBefore(r.end())) {
                return "Each time range must end after it starts (" + r.start() + " - " + r.end() + ").";
            }
            if (Math.abs(java.time.Duration.between(r.start(), r.end()).toMinutes()) < slotMinutes) {
                return "Each time range must be at least one slot long (" + slotMinutes + " minutes).";
            }
            if (i > 0 && sorted.get(i - 1).end().isAfter(r.start())) {
                return "Time ranges on the same day must not overlap.";
            }
        }
        return null;
    }
}
