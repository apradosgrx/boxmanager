package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Member;
import com.boxmanager.model.Specialty;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static com.boxmanager.service.Fixtures.NOW;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.session;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;

/** The e-mail files written to the outbox folder, and the calendar (.ics) text. */
class EmailAndCalendarTest {

    private static List<Path> filesIn(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.sorted().toList();
        }
    }

    // ---------- outbox ----------

    @Test
    void outbox_writesTheEmailAsATextFileAndTheAttachmentNextToIt(@TempDir Path folder) throws IOException {
        EmailOutbox outbox = new EmailOutbox(true, folder.toString(), Fixtures.clock());

        outbox.deliver("eva@boxmanager.test", "Your class is booked", "Hi Eva,\n\nSee you!", "class.ics", "BEGIN:VCALENDAR");

        List<Path> files = filesIn(folder);
        assertThat(files).hasSize(2);
        String mail = Files.readString(files.stream().filter(f -> f.toString().endsWith(".txt")).findFirst().orElseThrow());
        assertThat(mail).contains("To: eva@boxmanager.test", "Subject: Your class is booked", "Hi Eva,", "Attachment:");
        assertThat(files.stream().filter(f -> f.toString().endsWith("class.ics")).findFirst().orElseThrow())
                .hasContent("BEGIN:VCALENDAR");
    }

    @Test
    void outbox_whenDisabled_writesNothing(@TempDir Path folder) throws IOException {
        new EmailOutbox(false, folder.toString(), Fixtures.clock())
                .deliver("eva@boxmanager.test", "Subject", "Body", null, null);

        assertThat(filesIn(folder)).isEmpty();
    }

    @Test
    void outbox_twoEmailsToTheSamePersonInTheSameMillisecond_getDifferentFiles(@TempDir Path folder) throws IOException {
        EmailOutbox outbox = new EmailOutbox(true, folder.toString(), Fixtures.clock()); // the clock is frozen

        outbox.deliver("eva@boxmanager.test", "One", "Body", null, null);
        outbox.deliver("eva@boxmanager.test", "Two", "Body", null, null);

        assertThat(filesIn(folder)).hasSize(2);
    }

    @Test
    void senderWritesTheEmailWithTheSubjectOfItsChannel(@TempDir Path folder) throws IOException {
        var logs = org.mockito.Mockito.mock(com.boxmanager.repository.NotificationLogRepository.class);
        ConsoleNotificationSender sender = new ConsoleNotificationSender(logs,
                new EmailOutbox(true, folder.toString(), Fixtures.clock()), Fixtures.clock());

        sender.send(member("Eva", unlimited()), NotificationSender.CHANNEL_PAYMENT_RECEIVED, "We received 40 EUR.");

        String mail = Files.readString(filesIn(folder).get(0));
        assertThat(mail).contains("Subject: Payment received", "Hi Eva,", "We received 40 EUR.", "BoxManager");
    }

    // ---------- calendar file ----------

    private Booking booking(ClassSession session, boolean waiting) {
        Member eva = member("Eva", unlimited());
        return waiting ? Booking.waitlisted(eva, session, 1, NOW) : Booking.confirmed(eva, session, NOW);
    }

    @Test
    void calendar_hasOneEventPerBookingWithLocalTimes() {
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1).withHour(18), 10);

        String ics = CalendarFile.of(List.of(booking(session, false)), NOW);

        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n")
                .contains("BEGIN:VEVENT\r\n", "DTSTART:20260616T180000\r\n", "DTEND:20260616T190000\r\n",
                        "DTSTAMP:20260615T080000Z\r\n", "SUMMARY:HYROX class\r\n", "STATUS:CONFIRMED\r\n");
        assertThat(ics.split("BEGIN:VEVENT", -1)).hasSize(2);
    }

    @Test
    void calendar_markAWaitlistedBookingAsTentative() {
        ClassSession session = session(coach(Specialty.STRENGTH), NOW.plusDays(1), 10);

        String ics = CalendarFile.of(List.of(booking(session, true)), NOW);

        assertThat(ics).contains("SUMMARY:STRENGTH class (waitlist)", "STATUS:TENTATIVE");
    }

    @Test
    void calendar_escapesCommasAndSemicolons() {
        assertThat(CalendarFile.escape("Room A, floor 2; back\nline")).isEqualTo("Room A\\, floor 2\\; back\\nline");
    }

    @Test
    void calendar_withoutBookings_isAnEmptyValidCalendar() {
        assertThat(CalendarFile.of(List.of(), NOW)).doesNotContain("VEVENT").contains("BEGIN:VCALENDAR");
    }

    @Test
    void passwordReset_theEmailHoldsTheLink_butTheLogReadByStaffDoesNot(@TempDir Path folder) throws IOException {
        var logs = org.mockito.Mockito.mock(com.boxmanager.repository.NotificationLogRepository.class);
        ConsoleNotificationSender sender = new ConsoleNotificationSender(logs,
                new EmailOutbox(true, folder.toString(), Fixtures.clock()), Fixtures.clock());

        sender.send(member("Eva", unlimited()), NotificationSender.CHANNEL_PASSWORD_RESET,
                "Open http://localhost:8080/reset-password?token=SECRET123 to choose a new password.");

        assertThat(Files.readString(filesIn(folder).get(0))).contains("token=SECRET123", "Subject: Reset your BoxManager password");
        var saved = org.mockito.ArgumentCaptor.forClass(com.boxmanager.model.NotificationLog.class);
        org.mockito.Mockito.verify(logs).save(saved.capture());
        assertThat(saved.getValue().getMessage()).doesNotContain("SECRET123");
    }
}
