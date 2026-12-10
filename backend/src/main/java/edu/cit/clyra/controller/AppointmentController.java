package edu.cit.clyra.controller;

import edu.cit.clyra.dto.AppointmentStatusRequest;
import edu.cit.clyra.dto.BookAppointmentRequest;
import edu.cit.clyra.dto.DoctorSummary;
import edu.cit.clyra.dto.RescheduleRequest;
import edu.cit.clyra.dto.SlotResponse;
import edu.cit.clyra.model.Appointment;
import edu.cit.clyra.model.AuthenticatedUser;
import edu.cit.clyra.service.AppointmentService;
import edu.cit.clyra.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Role rules live in SecurityConfig (URL level) AND in AppointmentService (ownership level),
 * so a patient can never touch another patient's appointment even with a valid token.
 */
@RestController
@RequestMapping("/api")
public class AppointmentController {

    private final AppointmentService appointments;
    private final UserService users;

    public AppointmentController(AppointmentService appointments, UserService users) {
        this.appointments = appointments;
        this.users = users;
    }

    // ----------------------------------------------------- directory (any signed-in user)

    @GetMapping("/doctors")
    public List<DoctorSummary> doctors() {
        return users.listActiveDoctors().stream()
                .map(d -> new DoctorSummary(d.uid(), d.fullName())).toList();
    }

    @GetMapping("/doctors/{doctorUid}/slots")
    public List<SlotResponse> slots(@PathVariable String doctorUid, @RequestParam String date) {
        return appointments.getSlots(doctorUid, date);
    }

    // ----------------------------------------------------- patient

    @PostMapping("/appointments")
    public ResponseEntity<Appointment> book(@AuthenticationPrincipal AuthenticatedUser user,
                                            @Valid @RequestBody BookAppointmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(appointments.book(user, request));
    }

    @GetMapping("/appointments/my")
    public List<Appointment> mine(@AuthenticationPrincipal AuthenticatedUser user) {
        return appointments.listForPatient(user.uid());
    }

    @PatchMapping("/appointments/{id}/reschedule")
    public Appointment reschedule(@AuthenticationPrincipal AuthenticatedUser user,
                                  @PathVariable String id,
                                  @Valid @RequestBody RescheduleRequest request) {
        return appointments.reschedule(user, id, request);
    }

    // ----------------------------------------------------- patient (own), doctor (own), staff (any)

    @PatchMapping("/appointments/{id}/cancel")
    public Appointment cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String id) {
        return appointments.cancel(user, id);
    }

    // ----------------------------------------------------- doctor (own) and staff

    @PatchMapping("/appointments/{id}/status")
    public Appointment status(@AuthenticationPrincipal AuthenticatedUser user,
                              @PathVariable String id,
                              @Valid @RequestBody AppointmentStatusRequest request) {
        return appointments.updateStatus(user, id, request.status(), request.reason());
    }

    @GetMapping("/doctor/appointments")
    public List<Appointment> doctorAppointments(@AuthenticationPrincipal AuthenticatedUser user) {
        return appointments.listForDoctor(user.uid());
    }

    // ----------------------------------------------------- staff

    @GetMapping("/admin/appointments")
    public List<Appointment> allAppointments() {
        return appointments.listAll();
    }
}
