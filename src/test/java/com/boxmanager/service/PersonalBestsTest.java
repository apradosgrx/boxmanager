package com.boxmanager.service;

import com.boxmanager.model.Coach;
import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;

/** Personal bests and the "PR" marks, worked out from a client's records. */
class PersonalBestsTest {

    private final Member eva = member("Eva", unlimited());
    private final Coach hyroxCoach = coach(Specialty.HYROX);
    private final Coach strengthCoach = coach(Specialty.STRENGTH);

    private static <T extends PerformanceRecord> T withId(T record, long id) {
        ReflectionTestUtils.setField(record, "id", id);
        return record;
    }

    /** A race whose 16 parts are all {@code seconds} (so the total is 16 times that). */
    private HyroxRecord race(long id, LocalDate date, long seconds) {
        List<Long> parts = Collections.nCopies(8, seconds);
        return withId(new HyroxRecord(eva, hyroxCoach, date, parts, parts), id);
    }

    private StrengthRecord lift(long id, LocalDate date, String name, String kg, int reps) {
        return withId(new StrengthRecord(eva, strengthCoach, date, name, new BigDecimal(kg), reps), id);
    }

    @Test
    void withoutRecords_thereAreNoBests() {
        PersonalBests bests = PersonalBests.of(List.of());

        assertThat(bests.bestHyrox()).isNull();
        assertThat(bests.bestLifts()).isEmpty();
        assertThat(bests.personalBestIds()).isEmpty();
    }

    @Test
    void bestHyrox_isTheShortestTotalTime_andOnlyFasterRacesAreMarkedPr() {
        HyroxRecord first = race(1, LocalDate.of(2026, 3, 1), 300);   // total 4800 s: first race, a PR
        HyroxRecord slower = race(2, LocalDate.of(2026, 4, 1), 320);  // slower: no PR
        HyroxRecord fastest = race(3, LocalDate.of(2026, 5, 1), 280); // faster: PR
        HyroxRecord same = race(4, LocalDate.of(2026, 6, 1), 280);    // equal: not a new best

        PersonalBests bests = PersonalBests.of(List.of(same, fastest, slower, first)); // order does not matter

        assertThat(bests.bestHyrox()).isSameAs(fastest);
        assertThat(bests.personalBestIds()).containsExactlyInAnyOrder(1L, 3L);
    }

    @Test
    void bestLift_isTheHighestEstimatedOneRepMaxOfEachLift_ignoringLetterCase() {
        StrengthRecord squat1 = lift(10, LocalDate.of(2026, 3, 1), "Back Squat", "100", 5); // 116.67
        StrengthRecord squat2 = lift(11, LocalDate.of(2026, 4, 1), "back squat", "110", 3); // 121.00: PR
        StrengthRecord squat3 = lift(12, LocalDate.of(2026, 5, 1), "Back Squat", "105", 3); // 115.50: no PR
        StrengthRecord dead = lift(13, LocalDate.of(2026, 5, 2), "Deadlift", "120", 3);     // 132.00: first of its lift

        PersonalBests bests = PersonalBests.of(List.of(squat1, squat2, squat3, dead));

        assertThat(bests.bestLifts()).containsOnlyKeys("Back Squat", "Deadlift");
        assertThat(bests.bestLifts().get("Back Squat")).isSameAs(squat2);
        assertThat(bests.bestLifts().get("Deadlift")).isSameAs(dead);
        assertThat(bests.personalBestIds()).containsExactlyInAnyOrder(10L, 11L, 13L);
    }

    @Test
    void hyroxAndLiftsAreComparedSeparately() {
        HyroxRecord race = race(1, LocalDate.of(2026, 3, 1), 300);
        StrengthRecord lift = lift(2, LocalDate.of(2026, 3, 1), "Deadlift", "100", 1);

        PersonalBests bests = PersonalBests.of(List.of(race, lift));

        assertThat(bests.personalBestIds()).containsExactlyInAnyOrder(1L, 2L);
    }
}
