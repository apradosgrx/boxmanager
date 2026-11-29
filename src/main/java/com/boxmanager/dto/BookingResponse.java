package com.boxmanager.dto;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.Specialty;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/** A booking plus a human-readable message, e.g. "Session is full: member added to the waitlist (position 2)". */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BookingResponse(Long id, Long memberId, String memberCode, String memberName, Long sessionId,
                              Specialty sessionType, LocalDateTime sessionStart,
                              BookingStatus status, LocalDateTime bookedAt, Integer waitlistPosition,
                              String message) {

    public static BookingResponse from(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getMember().getId(), booking.getMember().getMemberCode(),
                booking.getMember().getFullName(), booking.getSession().getId(), booking.getSession().getType(),
                booking.getSession().getStart(), booking.getStatus(), booking.getBookedAt(),
                booking.getWaitlistPosition(), messageFor(booking));
    }

    private static String messageFor(Booking booking) {
        return switch (booking.getStatus()) {
            case BOOKED -> booking.getMember().getFullName() + " is booked";
            case WAITLISTED -> "Session is full: member added to the waitlist (position "
                    + booking.getWaitlistPosition() + ")";
            case ATTENDED -> "Attendance recorded";
            case NO_SHOW -> "Marked as no-show";
            case CANCELLED -> "Booking cancelled";
        };
    }
}
