package com.boxmanager.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClassSessionTest {

    private final Coach coach = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);

    private ClassSession session(int hour, int minute, int durationMinutes, int capacity) {
        return new ClassSession(Specialty.HYROX, coach, "Room A",
                LocalDateTime.of(2026, 6, 15, hour, minute), durationMinutes, capacity);
    }

    @Test
    void overlapsWith_sessionsShareMinutes_returnsTrue() {
        ClassSession first = session(10, 0, 60, 10);   // 10:00-11:00
        ClassSession second = session(10, 30, 60, 10); // 10:30-11:30

        assertThat(first.overlapsWith(second)).isTrue();
        assertThat(second.overlapsWith(first)).isTrue();
    }

    @Test
    void overlapsWith_back2BackSessions_returnsFalse() {
        ClassSession first = session(10, 0, 60, 10);  // 10:00-11:00
        ClassSession second = session(11, 0, 60, 10); // 11:00-12:00

        assertThat(first.overlapsWith(second)).isFalse();
    }

    @Test
    void isFull_whenBookedCountReachesCapacity() {
        ClassSession session = session(9, 0, 60, 2);

        session.reserveSpot();
        assertThat(session.isFull()).isFalse();
        session.reserveSpot();
        assertThat(session.isFull()).isTrue();
        assertThat(session.getSpotsLeft()).isZero();
    }

    @Test
    void reserveSpot_whenFull_throws() {
        ClassSession session = session(9, 0, 60, 1);
        session.reserveSpot();

        assertThatThrownBy(session::reserveSpot).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void confirmAttendance_beforeCompleted_throws() {
        ClassSession session = session(9, 0, 60, 5);

        assertThatThrownBy(() -> session.confirmAttendance(0))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void confirmAttendance_afterCompleted_storesCountAndFlag() {
        ClassSession session = session(9, 0, 60, 20);
        for (int i = 0; i < 12; i++) {
            session.reserveSpot();
        }
        session.markCompleted();

        session.confirmAttendance(12);

        assertThat(session.getAttendedCount()).isEqualTo(12);
        assertThat(session.isAttendanceConfirmed()).isTrue();
    }

    @Test
    void cancel_completedSession_throws() {
        ClassSession session = session(9, 0, 60, 5);
        session.markCompleted();

        assertThatThrownBy(session::cancel).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void constructor_zeroCapacity_throws() {
        assertThatThrownBy(() -> session(9, 0, 60, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
