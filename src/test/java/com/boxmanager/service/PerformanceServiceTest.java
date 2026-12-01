package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Member;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.CoachRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.PerformanceRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@ExtendWith(MockitoExtension.class)
class PerformanceServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long COACH_ID = 2L;
    private static final List<Long> RUNS = Collections.nCopies(8, 300L);
    private static final List<Long> STATIONS = Collections.nCopies(8, 60L);

    @Mock private PerformanceRecordRepository records;
    @Mock private CoachRepository coaches;
    @Mock private MemberRepository members;
    @Mock private PersonRepository users;

    private PerformanceService service;
    private final Member member = member("Luis", unlimited());

    @BeforeEach
    void setUp() {
        AccessControl access = new AccessControl(users);
        service = new PerformanceService(records, coaches, new MemberService(members, users, new BCryptPasswordEncoder(4), org.mockito.Mockito.mock(NotificationSender.class), access, Fixtures.clock()), access);
    }

    @Test
    void addHyroxRecord_byStrengthCoach_throwsUnauthorized() {
        Long actor = actingAs(users, Role.STRENGTH_COACH);

        assertThrows(UnauthorizedActionException.class, () ->
                service.addHyroxRecord(actor, MEMBER_ID, COACH_ID, TODAY, RUNS, STATIONS));
        verify(records, never()).save(any());
    }

    @Test
    void addStrengthRecord_byHyroxCoach_throwsUnauthorized() {
        Long actor = actingAs(users, Role.HYROX_COACH);

        assertThrows(UnauthorizedActionException.class, () ->
                service.addStrengthRecord(actor, MEMBER_ID, COACH_ID, TODAY, "Deadlift", BigDecimal.TEN, 5));
    }

    @Test
    void listForMember_byReceptionist_throwsUnauthorized() {
        Long actor = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () -> service.listForMember(actor, MEMBER_ID));
    }

    @Test
    void addHyroxRecord_withSevenRunSplits_throwsInvalidRequest() {
        Long actor = actingAs(users, Role.HYROX_COACH);
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach(Specialty.HYROX)));

        assertThrows(InvalidRequestException.class, () ->
                service.addHyroxRecord(actor, MEMBER_ID, COACH_ID, TODAY, Collections.nCopies(7, 300L), STATIONS));
    }

    @Test
    void addHyroxRecord_withStrengthCoachEntity_throwsInvalidRequest() {
        Long actor = actingAs(users, Role.HYROX_COACH);
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach(Specialty.STRENGTH)));

        assertThrows(InvalidRequestException.class, () ->
                service.addHyroxRecord(actor, MEMBER_ID, COACH_ID, TODAY, RUNS, STATIONS));
    }

    @Test
    void addStrengthRecord_byStrengthCoach_savesRecordWithEstimatedOneRepMax() {
        // Arrange
        Long actor = actingAs(users, Role.STRENGTH_COACH);
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach(Specialty.STRENGTH)));
        when(records.save(any(PerformanceRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        StrengthRecord record = service.addStrengthRecord(actor, MEMBER_ID, COACH_ID, TODAY,
                "Back Squat", new BigDecimal("100"), 5);

        // Assert
        assertThat(record.estimateOneRepMax()).isEqualByComparingTo("116.67");
    }
}
