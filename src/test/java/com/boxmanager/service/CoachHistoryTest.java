package com.boxmanager.service;

import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Specialty;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static com.boxmanager.service.Fixtures.NOW;
import static com.boxmanager.service.Fixtures.coach;
import static org.assertj.core.api.Assertions.assertThat;

/** The numbers of a coach's history: counted from the classes, with the clock frozen at 2026-06-15 08:00. */
class CoachHistoryTest {

    private final Coach ana = coach(Specialty.HYROX);

    /** A class that was taught: {@code booked} people reserved, {@code attended} came, attendance confirmed. */
    private ClassSession taught(LocalDateTime start, int capacity, int booked, int attended) {
        ClassSession session = new ClassSession(Specialty.HYROX, ana, "Room A", start, 60, capacity);
        for (int i = 0; i < booked; i++) {
            session.reserveSpot();
        }
        session.markCompleted();
        session.confirmAttendance(attended);
        return session;
    }

    private ClassSession taughtButNotConfirmed(LocalDateTime start, int booked) {
        ClassSession session = new ClassSession(Specialty.HYROX, ana, "Room A", start, 60, 10);
        for (int i = 0; i < booked; i++) {
            session.reserveSpot();
        }
        session.markCompleted();
        return session;
    }

    @Test
    void withoutClasses_everythingIsZero() {
        CoachHistory history = CoachHistory.of(ana, List.of(), 0, NOW);

        assertThat(history.completedClasses()).isZero();
        assertThat(history.averageAttended()).isZero();
        assertThat(history.averageFillPercent()).isZero();
        assertThat(history.attendancePercent()).isZero();
        assertThat(history.months()).isEmpty();
        assertThat(history.recent()).isEmpty();
    }

    @Test
    void countsTaughtCancelledUpcomingAndUnconfirmedClasses() {
        List<ClassSession> sessions = new ArrayList<>();
        sessions.add(taught(NOW.minusDays(10), 10, 8, 6));
        sessions.add(taught(NOW.minusDays(9), 10, 4, 4));
        sessions.add(taughtButNotConfirmed(NOW.minusDays(8), 5));
        ClassSession cancelled = new ClassSession(Specialty.HYROX, ana, "Room A", NOW.minusDays(7), 60, 10);
        cancelled.cancel();
        sessions.add(cancelled);
        sessions.add(new ClassSession(Specialty.HYROX, ana, "Room A", NOW.plusDays(2), 60, 10)); // still to come
        sessions.add(new ClassSession(Specialty.HYROX, ana, "Room A", NOW.minusDays(1), 60, 10)); // past, never taught

        CoachHistory history = CoachHistory.of(ana, sessions, 7, NOW);

        assertThat(history.completedClasses()).isEqualTo(3);
        assertThat(history.cancelledClasses()).isEqualTo(1);
        assertThat(history.upcomingClasses()).isEqualTo(1);
        assertThat(history.unconfirmedClasses()).isEqualTo(1);
        assertThat(history.resultsRecorded()).isEqualTo(7);
    }

    @Test
    void averagesUseOnlyTheClassesWithConfirmedAttendance_andFillUsesAllTaughtClasses() {
        List<ClassSession> sessions = List.of(
                taught(NOW.minusDays(10), 10, 8, 6),          // fill 80%, came 6 of 8
                taught(NOW.minusDays(9), 10, 4, 4),           // fill 40%, came 4 of 4
                taughtButNotConfirmed(NOW.minusDays(8), 10)); // fill 100%, no attendance figure

        CoachHistory history = CoachHistory.of(ana, sessions, 0, NOW);

        assertThat(history.averageAttended()).isEqualTo(5.0);                       // (6 + 4) / 2
        assertThat(history.averageFillPercent()).isCloseTo(73.33, org.assertj.core.data.Offset.offset(0.01)); // (80+40+100)/3
        assertThat(history.attendancePercent()).isCloseTo(83.33, org.assertj.core.data.Offset.offset(0.01));  // 10 of 12
    }

    @Test
    void groupsTaughtClassesByMonth_newestFirst() {
        List<ClassSession> sessions = List.of(
                taught(LocalDateTime.of(2026, 4, 10, 18, 0), 10, 10, 10),
                taught(LocalDateTime.of(2026, 5, 3, 18, 0), 10, 5, 5),
                taught(LocalDateTime.of(2026, 5, 20, 18, 0), 10, 5, 3));

        CoachHistory history = CoachHistory.of(ana, sessions, 0, NOW);

        assertThat(history.months()).extracting(CoachHistory.Month::month)
                .containsExactly(YearMonth.of(2026, 5), YearMonth.of(2026, 4));
        assertThat(history.months().get(0).classes()).isEqualTo(2);
        assertThat(history.months().get(0).averageAttended()).isEqualTo(4.0);
        assertThat(history.months().get(1).averageFillPercent()).isEqualTo(100.0);
    }

    @Test
    void recentList_hasAtMostFifteenClasses_newestFirst_andLeavesOutFutureOnes() {
        List<ClassSession> sessions = new ArrayList<>();
        for (int day = 1; day <= 20; day++) {
            sessions.add(taught(NOW.minusDays(day), 10, 5, 5));
        }
        sessions.add(new ClassSession(Specialty.HYROX, ana, "Room A", NOW.plusDays(1), 60, 10));

        CoachHistory history = CoachHistory.of(ana, sessions, 0, NOW);

        assertThat(history.recent()).hasSize(15);
        assertThat(history.recent().get(0).start()).isEqualTo(NOW.minusDays(1));
        assertThat(history.recent().get(14).start()).isEqualTo(NOW.minusDays(15));
    }
}
