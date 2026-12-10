package edu.cit.clyra.model;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;

import java.time.Instant;

/** A document of the Firestore "appointments" collection. Contains no credentials. */
public record Appointment(
        String id,
        String patientUid,
        String patientName,
        String patientPhone,
        String doctorUid,
        String doctorName,
        String date,        // yyyy-MM-dd (clinic time zone)
        String startTime,   // HH:mm
        String endTime,     // HH:mm
        String reason,
        AppointmentStatus status,
        String cancelledBy, // PATIENT / DOCTOR / STAFF, only when cancelled
        String declineReason, // optional note when staff/doctor declined
        Instant createdAt,
        Instant updatedAt
) {
    public static Appointment fromSnapshot(DocumentSnapshot d) {
        String s = d.getString("status");
        AppointmentStatus status;
        try {
            status = s == null ? AppointmentStatus.PENDING : AppointmentStatus.valueOf(s);
        } catch (IllegalArgumentException ex) {
            status = AppointmentStatus.CANCELLED;
        }
        return new Appointment(
                d.getId(),
                d.getString("patientUid"),
                d.getString("patientName"),
                d.getString("patientPhone"),
                d.getString("doctorUid"),
                d.getString("doctorName"),
                d.getString("date"),
                d.getString("startTime"),
                d.getString("endTime"),
                d.getString("reason"),
                status,
                d.getString("cancelledBy"),
                d.getString("declineReason"),
                toInstant(d.getTimestamp("createdAt")),
                toInstant(d.getTimestamp("updatedAt")));
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toDate().toInstant();
    }
}