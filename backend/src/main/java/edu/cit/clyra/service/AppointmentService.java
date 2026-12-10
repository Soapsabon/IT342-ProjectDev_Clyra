package edu.cit.clyra.service;

import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import edu.cit.clyra.dto.BookAppointmentRequest;
import edu.cit.clyra.dto.RescheduleRequest;
import edu.cit.clyra.dto.SlotResponse;
import edu.cit.clyra.exception.ApiException;
import edu.cit.clyra.model.Appointment;
import edu.cit.clyra.model.AppointmentStatus;
import edu.cit.clyra.model.AuthenticatedUser;
import edu.cit.clyra.model.Role;
import edu.cit.clyra.model.UserProfile;
import edu.cit.clyra.service.AvailabilityService.DaySlots;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/**
 * Booking and appointment management.
 *
 * <p>Double booking is prevented with a "slot lock" document {@code appointmentSlots/{doctor_date_time}}
 * that is created in the SAME Firestore transaction as the appointment. Two patients racing for one
 * slot cannot both succeed: the second transaction sees the lock and is rejected with HTTP 409.
 * The lock is deleted when the appointment is cancelled, declined or moved.
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);
    static final String APPOINTMENTS = "appointments";
    static final String SLOTS = "appointmentSlots";
    static final int MAX_DAYS_AHEAD = 60;

    private final Firestore firestore;
    private final UserService userService;
    private final AvailabilityService availabilityService;
    private final ZoneId zone;

    public AppointmentService(Firestore firestore,
                              UserService userService,
                              AvailabilityService availabilityService,
                              @Value("${clyra.clinic.zone:Asia/Manila}") String zoneId) {
        this.firestore = firestore;
        this.userService = userService;
        this.availabilityService = availabilityService;
        this.zone = ZoneId.of(zoneId);
    }

    // ================================================================== slots

    public List<SlotResponse> getSlots(String doctorUid, String dateText) {
        requireActiveDoctor(doctorUid);
        LocalDate date = parseDate(dateText);
        checkDateWindow(date);

        DaySlots day = availabilityService.daySlots(doctorUid, date);
        Set<String> booked = activeAppointmentsOfDoctor(doctorUid, date).stream()
                .map(Appointment::startTime).collect(Collectors.toSet());
        LocalDateTime now = LocalDateTime.now(zone);

        return day.starts().stream()
                .map(t -> new SlotResponse(
                        t.toString(),
                        t.plusMinutes(day.slotMinutes()).toString(),
                        date.atTime(t).isAfter(now) && !booked.contains(t.toString())))
                .toList();
    }

    // ================================================================== patient actions

    public Appointment book(AuthenticatedUser user, BookAppointmentRequest request) {
        UserProfile patient = userService.findByUid(user.uid())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Profile not found."));
        UserProfile doctor = requireActiveDoctor(request.doctorUid());

        LocalDate date = parseDate(request.date());
        LocalTime start = parseTime(request.startTime());
        DaySlots day = validateBookableSlot(doctor.uid(), date, start);
        String startText = start.toString();
        String endText = start.plusMinutes(day.slotMinutes()).toString();
        ensurePatientFree(patient.uid(), date.toString(), startText, null);

        DocumentReference slotRef = slotRef(doctor.uid(), date.toString(), startText);
        DocumentReference apptRef = firestore.collection(APPOINTMENTS).document();

        Map<String, Object> data = new HashMap<>();
        data.put("patientUid", patient.uid());
        data.put("patientName", patient.fullName());
        data.put("patientPhone", patient.phoneNumber());
        data.put("doctorUid", doctor.uid());
        data.put("doctorName", doctor.fullName());
        data.put("date", date.toString());
        data.put("startTime", startText);
        data.put("endTime", endText);
        data.put("reason", request.reason() == null ? "" : request.reason().trim());
        data.put("status", AppointmentStatus.PENDING.name());
        data.put("createdAt", FieldValue.serverTimestamp());
        data.put("updatedAt", FieldValue.serverTimestamp());

        runTx(tx -> {
            DocumentSnapshot lock = tx.get(slotRef).get();
            if (lock.exists()) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Sorry, that time slot was just booked. Please choose another one.");
            }
            tx.set(slotRef, slotLock(apptRef.getId(), doctor.uid(), date.toString(), startText));
            tx.set(apptRef, data);
            return null;
        });
        return load(apptRef.getId());
    }

    public Appointment reschedule(AuthenticatedUser user, String id, RescheduleRequest request) {
        Appointment current = load(id);
        if (!user.uid().equals(current.patientUid())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only change your own appointments.");
        }
        if (!current.status().isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "Only pending or confirmed appointments can be rescheduled.");
        }
        if (!startsInFuture(current)) {
            throw new ApiException(HttpStatus.CONFLICT, "Past appointments cannot be rescheduled.");
        }

        LocalDate date = parseDate(request.date());
        LocalTime start = parseTime(request.startTime());
        if (date.toString().equals(current.date()) && start.toString().equals(current.startTime())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please choose a different date or time.");
        }
        DaySlots day = validateBookableSlot(current.doctorUid(), date, start);
        String startText = start.toString();
        String endText = start.plusMinutes(day.slotMinutes()).toString();
        ensurePatientFree(user.uid(), date.toString(), startText, id);

        DocumentReference apptRef = firestore.collection(APPOINTMENTS).document(id);
        DocumentReference oldSlot = slotRef(current.doctorUid(), current.date(), current.startTime());
        DocumentReference newSlot = slotRef(current.doctorUid(), date.toString(), startText);

        runTx(tx -> {
            Appointment fresh = Appointment.fromSnapshot(tx.get(apptRef).get());
            if (!fresh.status().isActive()) {
                throw new ApiException(HttpStatus.CONFLICT, "This appointment can no longer be rescheduled.");
            }
            if (tx.get(newSlot).get().exists()) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Sorry, that time slot was just booked. Please choose another one.");
            }
            tx.set(newSlot, slotLock(id, current.doctorUid(), date.toString(), startText));
            tx.delete(oldSlot);
            Map<String, Object> update = new HashMap<>();
            update.put("date", date.toString());
            update.put("startTime", startText);
            update.put("endTime", endText);
            update.put("status", AppointmentStatus.PENDING.name()); // the doctor must confirm the new time
            update.put("updatedAt", FieldValue.serverTimestamp());
            tx.update(apptRef, update);
            return null;
        });
        return load(id);
    }

    // ================================================================== patient / doctor / staff

    /** Cancel: the patient (own), the doctor (own) or any staff member. Frees the time slot. */
    public Appointment cancel(AuthenticatedUser user, String id) {
        Appointment current = load(id);
        authorizeParticipant(user, current);
        if (!current.status().isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "Only pending or confirmed appointments can be cancelled.");
        }
        if (user.role() == Role.PATIENT && !startsInFuture(current)) {
            throw new ApiException(HttpStatus.CONFLICT, "Past appointments cannot be cancelled.");
        }

        DocumentReference apptRef = firestore.collection(APPOINTMENTS).document(id);
        DocumentReference slot = slotRef(current.doctorUid(), current.date(), current.startTime());
        runTx(tx -> {
            Appointment fresh = Appointment.fromSnapshot(tx.get(apptRef).get());
            if (!fresh.status().isActive()) {
                throw new ApiException(HttpStatus.CONFLICT, "This appointment was already updated.");
            }
            Map<String, Object> update = new HashMap<>();
            update.put("status", AppointmentStatus.CANCELLED.name());
            update.put("cancelledBy", user.role().name());
            update.put("updatedAt", FieldValue.serverTimestamp());
            tx.update(apptRef, update);
            tx.delete(slot);
            return null;
        });
        return load(id);
    }

    /** Doctor (own appointments) or staff: PENDING -> CONFIRMED or DECLINED, CONFIRMED -> COMPLETED. */
    public Appointment updateStatus(AuthenticatedUser user, String id, AppointmentStatus target, String reason) {
        if (target != AppointmentStatus.CONFIRMED && target != AppointmentStatus.COMPLETED
                && target != AppointmentStatus.DECLINED) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Status can only be set to CONFIRMED, DECLINED or COMPLETED. Use cancel to cancel.");
        }
        Appointment current = load(id);
        if (user.role() == Role.DOCTOR) {
            authorizeParticipant(user, current);
        } else if (user.role() != Role.STAFF) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have permission to change appointment status.");
        }

        if (target == AppointmentStatus.CONFIRMED && current.status() != AppointmentStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "Only pending appointments can be confirmed.");
        }
        if (target == AppointmentStatus.DECLINED && current.status() != AppointmentStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "Only pending appointments can be declined.");
        }
        if (target == AppointmentStatus.COMPLETED) {
            if (current.status() != AppointmentStatus.CONFIRMED) {
                throw new ApiException(HttpStatus.CONFLICT, "Only confirmed appointments can be completed.");
            }
            if (LocalDate.parse(current.date()).isAfter(LocalDate.now(zone))) {
                throw new ApiException(HttpStatus.CONFLICT, "An appointment can be completed on or after its date.");
            }
        }

        DocumentReference apptRef = firestore.collection(APPOINTMENTS).document(id);
        DocumentReference slot = slotRef(current.doctorUid(), current.date(), current.startTime());
        AppointmentStatus expected = current.status();
        String note = reason == null ? "" : reason.trim();
        runTx(tx -> {
            Appointment fresh = Appointment.fromSnapshot(tx.get(apptRef).get());
            if (fresh.status() != expected) {
                throw new ApiException(HttpStatus.CONFLICT, "This appointment was already updated. Please refresh.");
            }
            Map<String, Object> update = new HashMap<>();
            update.put("status", target.name());
            update.put("updatedAt", FieldValue.serverTimestamp());
            if (target == AppointmentStatus.DECLINED) {
                update.put("declineReason", note);
                tx.delete(slot); // a declined request frees its time slot
            }
            tx.update(apptRef, update);
            return null;
        });
        return load(id);
    }

    // ================================================================== lists

    public List<Appointment> listForPatient(String patientUid) {
        return query("patientUid", patientUid);
    }

    public List<Appointment> listForDoctor(String doctorUid) {
        return query("doctorUid", doctorUid);
    }

    public List<Appointment> listAll() {
        return sort(await(firestore.collection(APPOINTMENTS).get()).getDocuments().stream()
                .map(Appointment::fromSnapshot).toList());
    }

    private List<Appointment> query(String field, String value) {
        QuerySnapshot snap = await(firestore.collection(APPOINTMENTS).whereEqualTo(field, value).get());
        return sort(snap.getDocuments().stream().map(Appointment::fromSnapshot).toList());
    }

    private static List<Appointment> sort(List<Appointment> list) {
        return list.stream()
                .sorted(Comparator.comparing(Appointment::date, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Appointment::startTime, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    // ================================================================== rules and helpers

    private DaySlots validateBookableSlot(String doctorUid, LocalDate date, LocalTime start) {
        checkDateWindow(date);
        DaySlots day = availabilityService.daySlots(doctorUid, date);
        if (!day.starts().contains(start)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "That time is not within the doctor's available slots.");
        }
        if (!date.atTime(start).isAfter(LocalDateTime.now(zone))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Please choose a time in the future.");
        }
        return day;
    }

    private void checkDateWindow(LocalDate date) {
        LocalDate today = LocalDate.now(zone);
        if (date.isBefore(today)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Past dates cannot be booked.");
        }
        if (date.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Appointments can be booked up to " + MAX_DAYS_AHEAD + " days ahead.");
        }
    }

    private void ensurePatientFree(String patientUid, String date, String startTime, String ignoreId) {
        boolean clash = listForPatient(patientUid).stream()
                .anyMatch(a -> a.status().isActive()
                        && date.equals(a.date())
                        && startTime.equals(a.startTime())
                        && !a.id().equals(ignoreId));
        if (clash) {
            throw new ApiException(HttpStatus.CONFLICT, "You already have an appointment at that time.");
        }
    }

    private List<Appointment> activeAppointmentsOfDoctor(String doctorUid, LocalDate date) {
        QuerySnapshot snap = await(firestore.collection(APPOINTMENTS)
                .whereEqualTo("doctorUid", doctorUid)
                .whereEqualTo("date", date.toString())
                .get());
        return snap.getDocuments().stream()
                .map(Appointment::fromSnapshot)
                .filter(a -> a.status().isActive())
                .toList();
    }

    private void authorizeParticipant(AuthenticatedUser user, Appointment a) {
        boolean allowed = switch (user.role()) {
            case PATIENT -> user.uid().equals(a.patientUid());
            case DOCTOR -> user.uid().equals(a.doctorUid());
            case STAFF -> true;
        };
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You do not have access to this appointment.");
        }
    }

    private boolean startsInFuture(Appointment a) {
        return LocalDate.parse(a.date()).atTime(LocalTime.parse(a.startTime())).isAfter(LocalDateTime.now(zone));
    }

    private UserProfile requireActiveDoctor(String doctorUid) {
        UserProfile doctor = userService.findByUid(doctorUid)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Doctor not found."));
        if (doctor.role() != Role.DOCTOR || !doctor.active()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Doctor not found.");
        }
        return doctor;
    }

    private Appointment load(String id) {
        DocumentSnapshot snap = await(firestore.collection(APPOINTMENTS).document(id).get());
        if (!snap.exists()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Appointment not found.");
        }
        return Appointment.fromSnapshot(snap);
    }

    private DocumentReference slotRef(String doctorUid, String date, String startTime) {
        String id = doctorUid + "_" + date + "_" + startTime.replace(":", "");
        return firestore.collection(SLOTS).document(id);
    }

    private static Map<String, Object> slotLock(String appointmentId, String doctorUid, String date, String startTime) {
        Map<String, Object> lock = new HashMap<>();
        lock.put("appointmentId", appointmentId);
        lock.put("doctorUid", doctorUid);
        lock.put("date", date);
        lock.put("startTime", startTime);
        return lock;
    }

    private static LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid date. Use yyyy-MM-dd.");
        }
    }

    private static LocalTime parseTime(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid time. Use HH:mm.");
        }
    }

    // ---------------------------------------------------------------- firestore plumbing

    private <T> T runTx(Transaction.Function<T> body) {
        try {
            return firestore.runTransaction(body).get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The database request was interrupted.", ex);
        } catch (ExecutionException ex) {
            for (Throwable t = ex; t != null; t = t.getCause()) {
                if (t instanceof ApiException api) {
                    throw api; // a business rule rejected the request inside the transaction
                }
            }
            log.error("Firestore transaction failed: {}", ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The database is temporarily unavailable. Please try again.", ex);
        }
    }

    private static <T> T await(ApiFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The database request was interrupted.", ex);
        } catch (ExecutionException ex) {
            log.error("Firestore error: {}", ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The database is temporarily unavailable.", ex);
        }
    }
}