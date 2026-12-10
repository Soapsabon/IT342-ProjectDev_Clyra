package edu.cit.clyra.dto;

import edu.cit.clyra.model.AppointmentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AppointmentStatusRequest(
        @NotNull(message = "Status is required (CONFIRMED, DECLINED or COMPLETED)")
        AppointmentStatus status,

        @Size(max = 200, message = "Reason must be at most 200 characters")
        String reason
) {
}