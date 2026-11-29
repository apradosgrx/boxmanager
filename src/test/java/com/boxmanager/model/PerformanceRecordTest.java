package com.boxmanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PerformanceRecordTest {

    private final Member member = new Member("Luis", "Diaz", "luis@boxmanager.test", null);
    private final Coach hyroxCoach = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);
    private final LocalDate today = LocalDate.of(2026, 6, 15);

    @Test
    void hyroxRecord_totalTime_sumsRunsAndStations() {
        // Arrange: 8 runs of 300 s and 8 stations of 60 s = 2400 + 480 = 2880 s = 48 min
        List<Long> runs = Collections.nCopies(8, 300L);
        List<Long> stations = Collections.nCopies(8, 60L);
        HyroxRecord record = new HyroxRecord(member, hyroxCoach, today, runs, stations);

        // Act
        Duration total = record.totalTime();

        // Assert
        assertThat(total).isEqualTo(Duration.ofMinutes(48));
        assertThat(record.getSpecialty()).isEqualTo(Specialty.HYROX);
        assertThat(record.summary()).isEqualTo("HYROX total 0:48:00");
    }

    @Test
    void hyroxRecord_wrongNumberOfRuns_throws() {
        List<Long> runs = Collections.nCopies(7, 300L);
        List<Long> stations = Collections.nCopies(8, 60L);

        assertThatThrownBy(() -> new HyroxRecord(member, hyroxCoach, today, runs, stations))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hyroxRecord_negativeSplit_throws() {
        List<Long> runs = new java.util.ArrayList<>(Collections.nCopies(8, 300L));
        runs.set(3, -1L);
        List<Long> stations = Collections.nCopies(8, 60L);

        assertThatThrownBy(() -> new HyroxRecord(member, hyroxCoach, today, runs, stations))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void strengthRecord_estimateOneRepMax_usesEpleyFormula() {
        // Arrange: 100 kg × 5 reps → 100 × (1 + 5/30) = 116.666… → 116.67
        Coach strengthCoach = new Coach("Mo", "Lee", "mo@boxmanager.test", null, Specialty.STRENGTH);
        StrengthRecord record = new StrengthRecord(member, strengthCoach, today,
                "Back Squat", new BigDecimal("100"), 5);

        // Act
        BigDecimal oneRepMax = record.estimateOneRepMax();

        // Assert
        assertThat(oneRepMax).isEqualByComparingTo("116.67");
        assertThat(record.getSpecialty()).isEqualTo(Specialty.STRENGTH);
    }

    @Test
    void strengthRecord_zeroReps_throws() {
        Coach strengthCoach = new Coach("Mo", "Lee", "mo@boxmanager.test", null, Specialty.STRENGTH);

        assertThatThrownBy(() -> new StrengthRecord(member, strengthCoach, today,
                "Deadlift", new BigDecimal("140"), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void classSession_startsAtTimeAndEndsAfterDuration() {
        ClassSession session = new ClassSession(Specialty.HYROX, hyroxCoach, "Room A",
                LocalDateTime.of(2026, 6, 15, 9, 0), 45, 10);

        assertThat(session.getEnd()).isEqualTo(LocalDateTime.of(2026, 6, 15, 9, 45));
    }
}
