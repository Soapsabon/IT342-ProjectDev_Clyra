package edu.cit.clyra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record TimeRangeDto(
        @NotBlank(message = "Start time is required")
        @Pattern(regexp = ValidationPatterns.TIME, message = "Start time must be HH:mm (24-hour)")
        String start,

        @NotBlank(message = "End time is required")
        @Pattern(regexp = ValidationPatterns.TIME, message = "End time must be HH:mm (24-hour)")
        String end
) {
}
