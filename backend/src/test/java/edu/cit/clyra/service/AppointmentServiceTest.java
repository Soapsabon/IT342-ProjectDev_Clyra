package edu.cit.clyra.service;

import com.google.api.core.ApiFutures;
import com.google.api.core.SettableApiFuture;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import edu.cit.clyra.exception.ApiException;
import edu.cit.clyra.model.AppointmentStatus;
import edu.cit.clyra.model.AuthenticatedUser;
import edu.cit.clyra.model.Role;
import edu.cit.clyra.model.UserProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests the REAL appointment business rules (ownership, status rules, validation) and the
 * external-system failure handling. Only Firestore and the other services are mocked.
 */
class AppointmentServiceTest {

    private DocumentReference appointmentDoc;
    private UserService userService;
    private AppointmentService service;

    @BeforeEach
    void setUp() {
        Firestore firestore = mock(Firestore.class);
        CollectionReference appointments = mock(CollectionReference.class);
        appointmentDoc = mock(DocumentReference.class);
        userService = mock(UserService.class);
        when(firestore.collection("appointments")).thenReturn(appointments);
        when(appointments.document(anyString())).thenReturn(appointmentDoc);
        service = new AppointmentService(firestore, userService, mock(AvailabilityService.class), "Asia/Manila");
    }

    // ---------------------------------------------------------------- helpers

    private void givenAppointment(String patientUid, String doctorUid, String status) {
        DocumentSnapshot snap = mock(DocumentSnapshot.class);
        when(snap.exists()).thenReturn(true);
        when(snap.getId()).thenReturn("appt-1");
        when(snap.getString("patientUid")).thenReturn(patientUid);
        when(snap.getString("doctorUid")).thenReturn(doctorUid);
        when(snap.getString("status")).thenReturn(status);
        when(snap.getString("date")).thenReturn("2030-01-07");
        when(snap.getString("startTime")).thenReturn("09:00");
        when(appointmentDoc.get()).thenReturn(ApiFutures.immediateFuture(snap));
    }

    private static AuthenticatedUser user(String uid, Role role) {
        return new AuthenticatedUser(uid, uid + "@example.com", role);
    }

    private static UserProfile profile(String uid, Role role, boolean active) {
        return new UserProfile(uid, "Test " + role, uid + "@example.com", "09123456789",
                role, active, Instant.now(), Instant.now());
    }

    // ---------------------------------------------------------------- access to another user's record

    @Test
    void patientCannotCancelAnotherPatientsAppointment() {
        givenAppointment("patient-A", "doctor-1", "PENDING");
        ApiException ex = assertThrows(ApiException.class,
                () -> service.cancel(user("patient-B", Role.PATIENT), "appt-1"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void patientCannotRescheduleAnotherPatientsAppointment() {
        givenAppointment("patient-A", "doctor-1", "PENDING");
        ApiException ex = assertThrows(ApiException.class,
                () -> service.reschedule(user("patient-B", Role.PATIENT), "appt-1", null));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void doctorCannotChangeStatusOfAnotherDoctorsAppointment() {
        givenAppointment("patient-A", "doctor-1", "PENDING");
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateStatus(user("doctor-2", Role.DOCTOR), "appt-1",
                        AppointmentStatus.CONFIRMED, null));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void patientCannotChangeStatusEvenOfTheirOwnAppointment() {
        givenAppointment("patient-A", "doctor-1", "PENDING");
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateStatus(user("patient-A", Role.PATIENT), "appt-1",
                        AppointmentStatus.CONFIRMED, null));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void cancellingAnUnknownAppointmentIs404() {
        DocumentSnapshot missing = mock(DocumentSnapshot.class);
        when(missing.exists()).thenReturn(false);
        when(appointmentDoc.get()).thenReturn(ApiFutures.immediateFuture(missing));
        ApiException ex = assertThrows(ApiException.class,
                () -> service.cancel(user("patient-A", Role.PATIENT), "nope"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    // ---------------------------------------------------------------- business rules

    @Test
    void staffCannotDeclineAnAppointmentThatIsNotPending() {
        givenAppointment("patient-A", "doctor-1", "CONFIRMED");
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateStatus(user("staff-1", Role.STAFF), "appt-1",
                        AppointmentStatus.DECLINED, "no"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void statusEndpointCannotBeUsedToCancel() {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateStatus(user("staff-1", Role.STAFF), "appt-1",
                        AppointmentStatus.CANCELLED, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    // ---------------------------------------------------------------- invalid input

    @Test
    void slotsForAnUnknownDoctorIs404() {
        when(userService.findByUid("nobody")).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class, () -> service.getSlots("nobody", "2030-01-07"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void slotsForANonDoctorAccountIs404() {
        when(userService.findByUid("patient-A")).thenReturn(Optional.of(profile("patient-A", Role.PATIENT, true)));
        ApiException ex = assertThrows(ApiException.class, () -> service.getSlots("patient-A", "2030-01-07"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void slotsWithAnInvalidDateIs400() {
        when(userService.findByUid("doctor-1")).thenReturn(Optional.of(profile("doctor-1", Role.DOCTOR, true)));
        ApiException ex = assertThrows(ApiException.class, () -> service.getSlots("doctor-1", "tomorrow"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    // ---------------------------------------------------------------- external system (Firestore) failure

    @Test
    void firestoreFailureBecomesA503WithoutLeakingInternals() {
        when(appointmentDoc.get()).thenReturn(
                ApiFutures.<DocumentSnapshot>immediateFailedFuture(new RuntimeException("grpc: secret internal detail")));
        ApiException ex = assertThrows(ApiException.class,
                () -> service.cancel(user("patient-A", Role.PATIENT), "appt-1"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertFalse(ex.getMessage().contains("secret internal detail"));
    }

    @Test
    void firestoreSupportMapsFailuresTo503() {
        ApiException ex = assertThrows(ApiException.class,
                () -> FirestoreSupport.await(ApiFutures.<String>immediateFailedFuture(new RuntimeException("down"))));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
    }

    @Test
    void firestoreSupportKeepsBusinessRuleErrorsFromInsideATransaction() {
        ApiException original = new ApiException(HttpStatus.CONFLICT, "Slot just booked.");
        ApiException ex = assertThrows(ApiException.class,
                () -> FirestoreSupport.await(ApiFutures.<String>immediateFailedFuture(original)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }

    @Test
    void firestoreSupportGivesUpWhenTheDatabaseNeverAnswers() {
        // A future that never completes simulates a hung database. Takes about 8 seconds (the timeout).
        SettableApiFuture<String> neverCompletes = SettableApiFuture.create();
        ApiException ex = assertThrows(ApiException.class, () -> FirestoreSupport.await(neverCompletes));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertTrue(ex.getMessage().contains("too long"));
    }
}