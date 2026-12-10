package edu.cit.clyra.controller;

import edu.cit.clyra.dto.AvailabilityRequest;
import edu.cit.clyra.dto.AvailabilityResponse;
import edu.cit.clyra.dto.DoctorSummary;
import edu.cit.clyra.model.AuthenticatedUser;
import edu.cit.clyra.service.AvailabilityService;
import edu.cit.clyra.service.UserService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class AvailabilityController {

    private final AvailabilityService availability;
    private final UserService users;

    public AvailabilityController(AvailabilityService availability, UserService users) {
        this.availability = availability;
        this.users = users;
    }

    /** DOCTOR only (SecurityConfig): own weekly availability. */
    @GetMapping("/doctor/availability")
    public AvailabilityResponse myAvailability(@AuthenticationPrincipal AuthenticatedUser user) {
        return availability.get(user.uid());
    }

    @PutMapping("/doctor/availability")
    public AvailabilityResponse saveMyAvailability(@AuthenticationPrincipal AuthenticatedUser user,
                                                   @Valid @RequestBody AvailabilityRequest request) {
        return availability.save(user.uid(), request);
    }

    /** STAFF only (SecurityConfig): manage any doctor's availability. */
    @GetMapping("/admin/doctors")
    public List<DoctorSummary> doctorsForStaff() {
        return users.listActiveDoctors().stream()
                .map(d -> new DoctorSummary(d.uid(), d.fullName())).toList();
    }

    @GetMapping("/admin/availability/{doctorUid}")
    public AvailabilityResponse doctorAvailability(@PathVariable String doctorUid) {
        return availability.get(doctorUid);
    }

    @PutMapping("/admin/availability/{doctorUid}")
    public AvailabilityResponse saveDoctorAvailability(@PathVariable String doctorUid,
                                                       @Valid @RequestBody AvailabilityRequest request) {
        return availability.save(doctorUid, request);
    }
}
