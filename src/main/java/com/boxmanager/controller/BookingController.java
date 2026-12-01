package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.BookingRequest;
import com.boxmanager.dto.BookingResponse;
import com.boxmanager.dto.CancellationResponse;
import com.boxmanager.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/bookings")
@Tag(name = "Bookings")
public class BookingController {

    private final BookingService bookingService;
    private final Clock clock;

    public BookingController(BookingService bookingService, Clock clock) {
        this.bookingService = bookingService;
        this.clock = clock;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Book a member (RECEPTIONIST); status is BOOKED, or WAITLISTED when the class is full")
    public BookingResponse book(@ActingUser Long actorId, @Valid @RequestBody BookingRequest request) {
        return BookingResponse.from(bookingService.bookClass(actorId, request.memberId(), request.sessionId()));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel (RECEPTIONIST); < 12 h before start costs a credit and a fee; promotes the waitlist")
    public CancellationResponse cancel(@ActingUser Long actorId, @PathVariable Long id) {
        return CancellationResponse.from(bookingService.cancelBooking(actorId, id), LocalDate.now(clock));
    }

    @PostMapping("/{id}/attend")
    @Operation(summary = "Mark as attended (coach of that specialty)")
    public BookingResponse attend(@ActingUser Long actorId, @PathVariable Long id) {
        return BookingResponse.from(bookingService.markAttended(actorId, id));
    }

    @PostMapping("/{id}/check-in")
    @Operation(summary = "Check a client in at the front desk (RECEPTIONIST); only on the day of the class")
    public BookingResponse checkIn(@ActingUser Long actorId, @PathVariable Long id) {
        return BookingResponse.from(bookingService.checkIn(actorId, id));
    }

    @PostMapping("/{id}/no-show")
    @Operation(summary = "Mark as no-show (coach of that specialty); the credit is kept and a fee is invoiced")
    public BookingResponse noShow(@ActingUser Long actorId, @PathVariable Long id) {
        return BookingResponse.from(bookingService.markNoShow(actorId, id));
    }
}
