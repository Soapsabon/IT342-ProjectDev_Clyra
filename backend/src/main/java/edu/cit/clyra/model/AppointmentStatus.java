package edu.cit.clyra.model;

public enum AppointmentStatus {
    PENDING,    // booked by the patient, waiting for the doctor/staff to confirm
    CONFIRMED,
    COMPLETED,
    CANCELLED;

    /** Active appointments occupy their time slot. */
    public boolean isActive() {
        return this == PENDING || this == CONFIRMED;
    }
}
