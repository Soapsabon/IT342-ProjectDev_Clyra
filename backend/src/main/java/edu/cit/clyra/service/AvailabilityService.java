package edu.cit.clyra.service;

import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import edu.cit.clyra.dto.AvailabilityRequest;
import edu.cit.clyra.dto.AvailabilityResponse;
import edu.cit.clyra.dto.TimeRangeDto;
import edu.cit.clyra.exception.ApiException;
import edu.cit.clyra.model.Role;
import edu.cit.clyra.model.UserProfile;
import edu.cit.clyra.scheduling.SlotCalculator;
import edu.cit.clyra.scheduling.SlotCalculator.Range;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/** Weekly availability of doctors, stored in Firestore "availability/{doctorUid}". */
@Service
public class AvailabilityService {

    private static final Logger log = LoggerFactory.getLogger(AvailabilityService.class);
    static final String COLLECTION = "availability";
    private static final int DEFAULT_SLOT_MINUTES = 30;
    private static final int MAX_RANGES_PER_DAY = 6;

    /** Slot length and the start time of every bookable slot of one calendar day. */
    public record DaySlots(int slotMinutes, List<LocalTime> starts) {
    }

    private final Firestore firestore;
    private final UserService userService;

    public AvailabilityService(Firestore firestore, UserService userService) {
        this.firestore = firestore;
        this.userService = userService;
    }

    public AvailabilityResponse get(String doctorUid) {
        UserProfile doctor = requireDoctor(doctorUid);
        DocumentSnapshot snap = await(firestore.collection(COLLECTION).document(doctorUid).get());

        int slotMinutes = DEFAULT_SLOT_MINUTES;
        Map<String, List<TimeRangeDto>> days = emptyWeek();
        if (snap.exists()) {
            Long stored = snap.getLong("slotMinutes");
            if (stored != null) {
                slotMinutes = stored.intValue();
            }
            days = readDays(snap.get("days"), days);
        }
        return new AvailabilityResponse(doctorUid, doctor.fullName(), slotMinutes, days);
    }

    public AvailabilityResponse save(String doctorUid, AvailabilityRequest request) {
        requireDoctor(doctorUid);
        int slotMinutes = request.slotMinutes();
        if (!SlotCalculator.ALLOWED_SLOT_MINUTES.contains(slotMinutes)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Slot length must be 15, 30, 45 or 60 minutes.");
        }

        Map<String, Object> storedDays = new LinkedHashMap<>();
        for (Map.Entry<String, List<TimeRangeDto>> entry : request.days().entrySet()) {
            DayOfWeek day = parseDay(entry.getKey());
            List<TimeRangeDto> dtos = entry.getValue() == null ? List.of() : entry.getValue();
            if (dtos.isEmpty()) {
                continue; // a day without ranges simply means "not available"
            }
            if (dtos.size() > MAX_RANGES_PER_DAY) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "At most " + MAX_RANGES_PER_DAY + " time ranges per day are allowed.");
            }
            List<Range> ranges = new ArrayList<>();
            for (TimeRangeDto dto : dtos) {
                if (dto == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid time range.");
                }
                ranges.add(new Range(parseTime(dto.start()), parseTime(dto.end())));
            }
            String problem = SlotCalculator.validateRanges(ranges, slotMinutes);
            if (problem != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, prettyDay(day) + ": " + problem);
            }
            List<Map<String, String>> list = new ArrayList<>();
            ranges.stream().sorted(java.util.Comparator.comparing(Range::start)).forEach(r -> {
                Map<String, String> m = new HashMap<>();
                m.put("start", r.start().toString());
                m.put("end", r.end().toString());
                list.add(m);
            });
            storedDays.put(day.name(), list);
        }

        Map<String, Object> data = new HashMap<>();
        data.put("doctorUid", doctorUid);
        data.put("slotMinutes", slotMinutes);
        data.put("days", storedDays);
        data.put("updatedAt", FieldValue.serverTimestamp());
        await(firestore.collection(COLLECTION).document(doctorUid).set(data));
        return get(doctorUid);
    }

    /** Bookable slot starts for a doctor on a date (before subtracting existing bookings). */
    public DaySlots daySlots(String doctorUid, LocalDate date) {
        AvailabilityResponse availability = get(doctorUid);
        List<TimeRangeDto> dtos = availability.days().getOrDefault(date.getDayOfWeek().name(), List.of());
        List<Range> ranges = new ArrayList<>();
        for (TimeRangeDto dto : dtos) {
            ranges.add(new Range(parseTime(dto.start()), parseTime(dto.end())));
        }
        return new DaySlots(availability.slotMinutes(), SlotCalculator.slotStarts(ranges, availability.slotMinutes()));
    }

    // ------------------------------------------------------------------ helpers

    private UserProfile requireDoctor(String doctorUid) {
        UserProfile profile = userService.findByUid(doctorUid)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Doctor not found."));
        if (profile.role() != Role.DOCTOR) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Doctor not found.");
        }
        return profile;
    }

    private static Map<String, List<TimeRangeDto>> emptyWeek() {
        Map<String, List<TimeRangeDto>> week = new LinkedHashMap<>();
        for (DayOfWeek d : DayOfWeek.values()) {
            week.put(d.name(), new ArrayList<>());
        }
        return week;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, List<TimeRangeDto>> readDays(Object raw, Map<String, List<TimeRangeDto>> week) {
        if (!(raw instanceof Map<?, ?> map)) {
            return week;
        }
        for (Map.Entry<?, ?> e : map.entrySet()) {
            String key = String.valueOf(e.getKey());
            if (!week.containsKey(key) || !(e.getValue() instanceof List<?> list)) {
                continue;
            }
            List<TimeRangeDto> ranges = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    ranges.add(new TimeRangeDto(String.valueOf(m.get("start")), String.valueOf(m.get("end"))));
                }
            }
            week.put(key, ranges);
        }
        return week;
    }

    private static DayOfWeek parseDay(String value) {
        try {
            return DayOfWeek.valueOf(value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown day: " + value);
        }
    }

    private static LocalTime parseTime(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException | NullPointerException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid time: " + value);
        }
    }

    private static String prettyDay(DayOfWeek d) {
        return d.name().charAt(0) + d.name().substring(1).toLowerCase(Locale.ROOT);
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
