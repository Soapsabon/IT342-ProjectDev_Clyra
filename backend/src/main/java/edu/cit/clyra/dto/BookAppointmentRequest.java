package edu.cit.clyra.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BookAppointmentRequest(
        @NotBlank(message = "Doctor is required")
        String doctorUid,

        @NotBlank(message = "Date is required")
        @Pattern(regexp = ValidationPatterns.DATE, message = "Date must be yyyy-MM-dd")
        String date,

        @NotBlank(message = "Time is required")
        @Pattern(regexp = ValidationPatterns.TIME, message = "Time must be HH:mm (24-hour)")
        String startTime,

        // Optional (SRS Appendix D): the reason may be left empty.
        @Size(max = 300, message = "Reason must be at most 300 characters")
        String reason
) {
}