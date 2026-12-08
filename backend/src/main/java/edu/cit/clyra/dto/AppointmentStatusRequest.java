package edu.cit.clyra.dto;

import edu.cit.clyra.model.AppointmentStatus;
import jakarta.validation.constraints.NotNull;

public record AppointmentStatusRequest(
        @NotNull(message = "Status is required (CONFIRMED or COMPLETED)")
        AppointmentStatus status
) {
}
