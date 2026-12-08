package edu.cit.clyra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RescheduleRequest(
        @NotBlank(message = "Date is required")
        @Pattern(regexp = ValidationPatterns.DATE, message = "Date must be yyyy-MM-dd")
        String date,

        @NotBlank(message = "Time is required")
        @Pattern(regexp = ValidationPatterns.TIME, message = "Time must be HH:mm (24-hour)")
        String startTime
) {
}
