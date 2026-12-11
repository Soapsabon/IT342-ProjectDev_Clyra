package edu.cit.clyra;

import com.google.cloud.firestore.Firestore;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;
import edu.cit.clyra.exception.ApiException;
import edu.cit.clyra.model.Role;
import edu.cit.clyra.model.UserProfile;
import edu.cit.clyra.service.AppointmentService;
import edu.cit.clyra.service.AvailabilityService;
import edu.cit.clyra.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every failure must come back as the same JSON shape, with the right status and no internals. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ErrorHandlingIntegrationTest {

    @Autowired MockMvc mvc;
    @MockBean FirebaseAuth firebaseAuth;
    @MockBean Firestore firestore;
    @MockBean UserService userService;
    @MockBean AppointmentService appointmentService;
    @MockBean AvailabilityService availabilityService;

    @BeforeEach
    void setUp() throws Exception {
        FirebaseToken decoded = mock(FirebaseToken.class);
        when(decoded.getUid()).thenReturn("patient-uid");
        when(firebaseAuth.verifyIdToken("patient-token", true)).thenReturn(decoded);
        when(userService.findByUid("patient-uid")).thenReturn(Optional.of(new UserProfile(
                "patient-uid", "Test PATIENT", "patient@example.com", "09123456789",
                Role.PATIENT, true, Instant.now(), Instant.now())));
    }

    private static final String AUTH = "Bearer patient-token";

    @Test
    void externalSystemFailureReturns503Json() throws Exception {
        when(appointmentService.listForPatient("patient-uid")).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The database is temporarily unavailable."));
        mvc.perform(get("/api/appointments/my").header("Authorization", AUTH))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value("The database is temporarily unavailable."))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void unexpectedErrorReturns500WithoutInternalDetails() throws Exception {
        when(appointmentService.listForPatient("patient-uid"))
                .thenThrow(new IllegalStateException("secret internal detail"));
        mvc.perform(get("/api/appointments/my").header("Authorization", AUTH))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Something went wrong. Please try again."))
                .andExpect(content().string(not(containsString("secret internal detail"))));
    }

    @Test
    void missingRequiredParameterReturns400() throws Exception {
        mvc.perform(get("/api/doctors/doctor-1/slots").header("Authorization", AUTH))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("date")));
    }

    @Test
    void malformedJsonBodyReturns400() throws Exception {
        mvc.perform(post("/api/appointments").header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void wrongContentTypeReturns415() throws Exception {
        mvc.perform(post("/api/appointments").header("Authorization", AUTH)
                        .contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void unknownEndpointForASignedInUserReturns404Json() throws Exception {
        mvc.perform(get("/api/does-not-exist").header("Authorization", AUTH))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}