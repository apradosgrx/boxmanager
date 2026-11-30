package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.BookingResponse;
import com.boxmanager.dto.CoachResponse;
import com.boxmanager.dto.CreateSessionRequest;
import com.boxmanager.dto.SessionResponse;
import com.boxmanager.model.ClassSession;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.ScheduleGeneratorService;
import com.boxmanager.service.ScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Schedule")
public class SessionController {

    private final ScheduleService scheduleService;
    private final BookingService bookingService;
    private final ScheduleGeneratorService generator;

    public SessionController(ScheduleService scheduleService, BookingService bookingService,
                             ScheduleGeneratorService generator) {
        this.generator = generator;
        this.scheduleService = scheduleService;
        this.bookingService = bookingService;
    }

    @GetMapping("/sessions")
    @Operation(summary = "Sessions of the week containing weekOf (default: this week)")
    public List<SessionResponse> week(@ActingUser Long actorId,
                                      @RequestParam(required = false)
                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekOf) {
        return scheduleService.sessionsInWeekOf(actorId, weekOf).stream().map(SessionResponse::from).toList();
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Schedule a session (RECEPTIONIST); rejects coach/room overlaps and wrong specialty")
    public SessionResponse create(@ActingUser Long actorId, @Valid @RequestBody CreateSessionRequest request) {
        ClassSession session = scheduleService.createSession(actorId, request.type(), request.coachId(),
                request.room(), request.start(), request.durationMinutes(), request.capacity());
        return SessionResponse.from(session);
    }

    @PostMapping("/sessions/generate")
    @Operation(summary = "Fill the next weeks from the weekly timetable (RECEPTIONIST); only missing classes are added")
    public Map<String, Integer> generate(@ActingUser Long actorId, @RequestParam(defaultValue = "4") int weeks) {
        return Map.of("created", generator.generate(actorId, weeks), "weeks", weeks);
    }

    @GetMapping("/sessions/{id}")
    public SessionResponse get(@ActingUser Long actorId, @PathVariable Long id) {
        return SessionResponse.from(scheduleService.get(actorId, id));
    }

    @PostMapping("/sessions/{id}/cancel")
    @Operation(summary = "Cancel a session (RECEPTIONIST); booked members are refunded and notified")
    public SessionResponse cancel(@ActingUser Long actorId, @PathVariable Long id) {
        return SessionResponse.from(scheduleService.cancelSession(actorId, id));
    }

    @PostMapping("/sessions/{id}/confirm-attendance")
    @Operation(summary = "Complete the session and confirm attendance (coach of that specialty)")
    public SessionResponse confirmAttendance(@ActingUser Long actorId, @PathVariable Long id) {
        return SessionResponse.from(bookingService.confirmAttendance(actorId, id));
    }

    @GetMapping("/sessions/{id}/bookings")
    public List<BookingResponse> bookings(@ActingUser Long actorId, @PathVariable Long id) {
        return bookingService.listForSession(actorId, id).stream().map(BookingResponse::from).toList();
    }

    @GetMapping("/coaches")
    public List<CoachResponse> coaches(@ActingUser Long actorId) {
        return scheduleService.listCoaches(actorId).stream().map(CoachResponse::from).toList();
    }
}
