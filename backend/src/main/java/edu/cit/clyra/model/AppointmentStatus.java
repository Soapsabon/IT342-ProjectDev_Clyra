package edu.cit.clyra.model;

public enum AppointmentStatus {
    PENDING,    // booked by the patient, waiting for staff/doctor review
    CONFIRMED,
    COMPLETED,
    CANCELLED,
    DECLINED;   // staff/doctor rejected the pending request

    /** Active appointments occupy their time slot. */
    public boolean isActive() {
        return this == PENDING || this == CONFIRMED;
    }
}