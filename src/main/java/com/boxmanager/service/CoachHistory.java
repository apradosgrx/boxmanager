package com.boxmanager.service;

import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How a coach has been doing, worked out from their classes: how many they taught, how full and how well attended
 * they were, how many were cancelled, and how often attendance was left unconfirmed (which blocks their pay).
 *
 * @param coachId            the coach
 * @param coachName          full name
 * @param specialty          HYROX or STRENGTH
 * @param completedClasses   classes already taught (status COMPLETED)
 * @param cancelledClasses   classes that were cancelled
 * @param upcomingClasses    classes still to come
 * @param unconfirmedClasses taught classes whose attendance the coach never confirmed
 * @param averageAttended    average people who came, over the classes with confirmed attendance
 * @param averageFillPercent average of booked / capacity, over the taught classes
 * @param attendancePercent  people who came / people booked, over the classes with confirmed attendance
 * @param resultsRecorded    HYROX and strength results the coach wrote
 * @param months             one line per month with taught classes, newest first
 * @param recent             the last classes taught or cancelled, newest first
 */
public record CoachHistory(Long coachId, String coachName, Specialty specialty, int completedClasses,
                           int cancelledClasses, int upcomingClasses, int unconfirmedClasses, double averageAttended,
                           double averageFillPercent, double attendancePercent, long resultsRecorded,
                           List<Month> months, List<Row> recent) {

    /** Taught classes in one month. */
    public record Month(YearMonth month, int classes, double averageAttended, double averageFillPercent) {
    }

    /** One class in the recent list. */
    public record Row(Long sessionId, LocalDateTime start, Specialty type, String room, SessionStatus status,
                      int booked, int attended, int capacity, boolean attendanceConfirmed) {
    }

    private static final int RECENT = 15;

    /** Works the numbers out. {@code sessions} are all the classes of the coach, in any order. */
    public static CoachHistory of(Coach coach, List<ClassSession> sessions, long resultsRecorded, LocalDateTime now) {
        List<ClassSession> completed = sessions.stream().filter(s -> s.getStatus() == SessionStatus.COMPLETED).toList();
        List<ClassSession> confirmed = completed.stream().filter(ClassSession::isAttendanceConfirmed).toList();
        int cancelled = (int) sessions.stream().filter(s -> s.getStatus() == SessionStatus.CANCELLED).count();
        int upcoming = (int) sessions.stream()
                .filter(s -> s.getStatus() == SessionStatus.SCHEDULED && s.getStart().isAfter(now)).count();

        Map<YearMonth, List<ClassSession>> byMonth = new TreeMap<>(Comparator.reverseOrder());
        for (ClassSession session : completed) {
            byMonth.computeIfAbsent(YearMonth.from(session.getStart()), m -> new java.util.ArrayList<>()).add(session);
        }
        List<Month> months = byMonth.entrySet().stream().map(e -> new Month(e.getKey(), e.getValue().size(),
                averageAttended(e.getValue()), fillPercent(e.getValue()))).toList();

        List<Row> recent = sessions.stream()
                .filter(s -> s.getStatus() == SessionStatus.COMPLETED || s.getStatus() == SessionStatus.CANCELLED)
                .sorted(Comparator.comparing(ClassSession::getStart).reversed()).limit(RECENT)
                .map(s -> new Row(s.getId(), s.getStart(), s.getType(), s.getRoom(), s.getStatus(), s.getBookedCount(),
                        s.getAttendedCount(), s.getCapacity(), s.isAttendanceConfirmed())).toList();

        int attendedTotal = confirmed.stream().mapToInt(ClassSession::getAttendedCount).sum();
        int bookedTotal = confirmed.stream().mapToInt(ClassSession::getBookedCount).sum();
        double attendancePercent = bookedTotal == 0 ? 0 : 100.0 * attendedTotal / bookedTotal;

        return new CoachHistory(coach.getId(), coach.getFullName(), coach.getSpecialty(), completed.size(), cancelled,
                upcoming, completed.size() - confirmed.size(), averageAttended(completed), fillPercent(completed),
                attendancePercent, resultsRecorded, months, recent);
    }

    /** Average people who came, only over classes whose attendance was confirmed (0 when there are none). */
    private static double averageAttended(List<ClassSession> sessions) {
        return sessions.stream().filter(ClassSession::isAttendanceConfirmed)
                .mapToInt(ClassSession::getAttendedCount).average().orElse(0);
    }

    private static double fillPercent(List<ClassSession> sessions) {
        return sessions.stream().filter(s -> s.getCapacity() > 0)
                .mapToDouble(s -> 100.0 * s.getBookedCount() / s.getCapacity()).average().orElse(0);
    }

    /** The class date, for the pages. */
    public static LocalDate dayOf(Row row) {
        return row.start().toLocalDate();
    }
}
