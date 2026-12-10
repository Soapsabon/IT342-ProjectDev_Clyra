package edu.cit.clyra.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/** Weekly availability: day name (MONDAY..SUNDAY) -> time ranges, plus the slot length in minutes. */
public record AvailabilityRequest(
        @NotNull(message = "Slot length is required")
        Integer slotMinutes,

        @NotNull(message = "Days are required")
        Map<String, List<@Valid TimeRangeDto>> days
) {
}
