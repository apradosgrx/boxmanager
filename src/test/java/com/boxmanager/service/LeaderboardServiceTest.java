package com.boxmanager.service;

import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Coach;
import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.repository.PerformanceRecordRepository;
import com.boxmanager.repository.PersonRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/** The leaderboard: who appears (only those who opted in), in which order, with which name. */
@ExtendWith(MockitoExtension.class)
class LeaderboardServiceTest {

    @Mock private PerformanceRecordRepository records;
    @Mock private PersonRepository users;

    private LeaderboardService service;
    private final Coach hyroxCoach = coach(Specialty.HYROX);
    private final Coach strengthCoach = coach(Specialty.STRENGTH);

    @BeforeEach
    void setUp() {
        service = new LeaderboardService(records, new AccessControl(users));
    }

    private Member client(String first, String last, long id, boolean onBoard) {
        Member member = member(first, unlimited());
        ReflectionTestUtils.setField(member, "firstName", first);
        ReflectionTestUtils.setField(member, "lastName", last);
        ReflectionTestUtils.setField(member, "id", id);
        member.setShowOnLeaderboard(onBoard);
        return member;
    }

    private HyroxRecord race(Member who, long id, int month, long seconds) {
        List<Long> parts = Collections.nCopies(8, seconds);
        HyroxRecord record = new HyroxRecord(who, hyroxCoach, LocalDate.of(2026, month, 1), parts, parts);
        ReflectionTestUtils.setField(record, "id", id);
        return record;
    }

    private StrengthRecord lift(Member who, long id, String name, String kg, int reps) {
        StrengthRecord record = new StrengthRecord(who, strengthCoach, LocalDate.of(2026, 5, 1), name, new BigDecimal(kg), reps);
        ReflectionTestUtils.setField(record, "id", id);
        return record;
    }

    @Test
    void hyrox_showsOnlyClientsWhoOptedIn_oneBestRacePerClient_fastestFirst() {
        Member laura = client("Laura", "Gomez", 1, true);
        Member diego = client("Diego", "Martin", 2, true);
        Member shy = client("Shy", "Person", 3, false);
        Long actor = actingAs(users, Role.CLIENT);
        when(records.findAll()).thenReturn(List.<PerformanceRecord>of(
                race(laura, 1, 3, 300), race(laura, 2, 4, 280),    // Laura's best: 280 * 16
                race(diego, 3, 3, 270),                            // Diego is faster
                race(shy, 4, 3, 100)));                            // did not opt in: never shown

        List<LeaderboardService.HyroxEntry> board = service.hyrox(actor, 10);

        assertThat(board).extracting(LeaderboardService.HyroxEntry::name).containsExactly("Diego M.", "Laura G.");
        assertThat(board).extracting(LeaderboardService.HyroxEntry::rank).containsExactly(1, 2);
        assertThat(board.get(1).totalSeconds()).isEqualTo(280 * 16);
    }

    @Test
    void hyrox_marksTheLineOfTheReader_andRespectsTheLimit() {
        Member laura = client("Laura", "Gomez", 100, true); // 100 is the id of the acting user in the test fixtures
        Member diego = client("Diego", "Martin", 2, true);
        actingAs(users, Role.CLIENT);
        when(records.findAll()).thenReturn(List.<PerformanceRecord>of(race(laura, 1, 3, 300), race(diego, 2, 3, 200)));

        List<LeaderboardService.HyroxEntry> top1 = service.hyrox(Fixtures.ACTOR_ID, 1);
        List<LeaderboardService.HyroxEntry> both = service.hyrox(Fixtures.ACTOR_ID, 5);

        assertThat(top1).hasSize(1);
        assertThat(both).extracting(LeaderboardService.HyroxEntry::mine).containsExactly(false, true);
    }

    @Test
    void strength_ranksByEstimatedOneRepMaxOfTheChosenLift_ignoringLetterCase() {
        Member laura = client("Laura", "Gomez", 1, true);
        Member diego = client("Diego", "Martin", 2, true);
        actingAs(users, Role.RECEPTIONIST);
        when(records.findAll()).thenReturn(List.<PerformanceRecord>of(
                lift(laura, 1, "Deadlift", "120", 3),      // 132.00
                lift(diego, 2, "deadlift", "140", 1),      // 144.67
                lift(diego, 3, "Back Squat", "100", 5)));  // another lift

        List<LeaderboardService.StrengthEntry> board = service.strength(Fixtures.ACTOR_ID, " DEADLIFT ", 10);

        assertThat(board).extracting(LeaderboardService.StrengthEntry::name).containsExactly("Diego M.", "Laura G.");
        assertThat(board.get(1).oneRepMax()).isEqualByComparingTo("132.00");
        assertThat(service.strength(Fixtures.ACTOR_ID, "Unknown lift", 10)).isEmpty();
    }

    @Test
    void lifts_listsTheLiftsOfClientsOnTheBoard_alphabetically_withoutDuplicates() {
        Member laura = client("Laura", "Gomez", 1, true);
        Member shy = client("Shy", "Person", 3, false);
        actingAs(users, Role.HYROX_COACH);
        when(records.findAll()).thenReturn(List.<PerformanceRecord>of(
                lift(laura, 1, "Deadlift", "100", 1), lift(laura, 2, "deadlift", "110", 1),
                lift(laura, 3, "Back Squat", "100", 1), lift(shy, 4, "Bench Press", "80", 1)));

        assertThat(service.lifts(Fixtures.ACTOR_ID)).containsExactly("Back Squat", "Deadlift");
    }

    @Test
    void publicName_isTheFirstNameAndTheInitialOfTheLastName() {
        assertThat(LeaderboardService.publicName(client("Laura", "gomez ruiz", 1, true))).isEqualTo("Laura G.");
        assertThat(LeaderboardService.publicName(client("Ana", "O'Brien", 2, true))).isEqualTo("Ana O.");
    }

    @Test
    void financeCannotReadTheLeaderboard() {
        Long finance = actingAs(users, Role.FINANCE);

        assertThrows(UnauthorizedActionException.class, () -> service.hyrox(finance, 10));
        assertThrows(UnauthorizedActionException.class, () -> service.strength(finance, "Deadlift", 10));
        assertThrows(UnauthorizedActionException.class, () -> service.lifts(finance));
    }
}
