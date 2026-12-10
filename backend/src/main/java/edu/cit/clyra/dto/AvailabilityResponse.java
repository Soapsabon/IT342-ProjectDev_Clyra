package edu.cit.clyra.dto;

import java.util.List;
import java.util.Map;

public record AvailabilityResponse(
        String doctorUid,
        String doctorName,
        int slotMinutes,
        Map<String, List<TimeRangeDto>> days
) {
}
