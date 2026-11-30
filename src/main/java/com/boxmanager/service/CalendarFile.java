package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Builds an iCalendar (.ics) text file, which Google Calendar, Apple Calendar and Outlook can import: that is
 * how a client "syncs" their classes to their own calendar. It is plain text, written by hand: one VEVENT per
 * booking. Times are "floating" (no time zone), so they show at the same clock time as the gym's schedule.
 */
public final class CalendarFile {

    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final String NEW_LINE = "\r\n"; // the iCalendar format requires CRLF

    private CalendarFile() {
    }

    /** One calendar with one event per booking (a waitlisted booking is marked TENTATIVE). */
    public static String of(List<Booking> bookings, LocalDateTime now) {
        StringBuilder text = new StringBuilder();
        line(text, "BEGIN:VCALENDAR");
        line(text, "VERSION:2.0");
        line(text, "PRODID:-//BoxManager//Classes//EN");
        line(text, "CALSCALE:GREGORIAN");
        line(text, "METHOD:PUBLISH");
        for (Booking booking : bookings) {
            event(text, booking, now);
        }
        line(text, "END:VCALENDAR");
        return text.toString();
    }

    private static void event(StringBuilder text, Booking booking, LocalDateTime now) {
        ClassSession session = booking.getSession();
        boolean waiting = booking.getStatus() == BookingStatus.WAITLISTED;
        line(text, "BEGIN:VEVENT");
        line(text, "UID:booking-" + booking.getId() + "@boxmanager");
        line(text, "DTSTAMP:" + UTC.format(now.atOffset(ZoneOffset.UTC)));
        line(text, "DTSTART:" + LOCAL.format(session.getStart()));
        line(text, "DTEND:" + LOCAL.format(session.getEnd()));
        line(text, "SUMMARY:" + escape(session.getType() + " class" + (waiting ? " (waitlist)" : "")));
        line(text, "LOCATION:" + escape("BoxManager, " + session.getRoom()));
        line(text, "DESCRIPTION:" + escape("Coach: " + session.getCoach().getFullName()
                + (waiting ? ". You are on the waitlist; you will get an e-mail if a spot opens." : "")));
        line(text, "STATUS:" + (waiting ? "TENTATIVE" : "CONFIRMED"));
        line(text, "END:VEVENT");
    }

    private static void line(StringBuilder text, String value) {
        text.append(value).append(NEW_LINE);
    }

    /** Commas, semicolons, backslashes and line breaks have a special meaning in iCalendar text values. */
    static String escape(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n");
    }
}
