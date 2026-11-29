package com.boxmanager.service;

import com.boxmanager.exception.InvalidPaymentRuleException;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.SessionNotEligibleException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.PayRuleType;
import com.boxmanager.model.Role;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.boxmanager.service.Fixtures.NOW;
import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.completedSession;
import static com.boxmanager.service.Fixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CoachPayServiceTest {

    private static final Long SESSION_ID = 4L;
    private static final Long COACH_ID = 1L;

    @Mock private ClassSessionRepository sessions;
    @Mock private CoachRepository coaches;
    @Mock private AuditService audit;
    @Mock private AppUserRepository users;

    private CoachPayService service;
    private final Coach coach = coach(Specialty.STRENGTH);

    @BeforeEach
    void setUp() {
        service = new CoachPayService(sessions, coaches, audit, new AccessControl(users));
    }

    @Test
    void calculateForSession_perAttendee3EurTimes12Attendees_returns36() {
        // Arrange
        Long actor = actingAs(users, Role.FINANCE);
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(completedSession(coach, 12)));

        // Act
        BigDecimal pay = service.calculateForSession(actor, PayRuleType.PER_ATTENDEE, new BigDecimal("3"), SESSION_ID);

        // Assert
        assertThat(pay).isEqualByComparingTo("36.00");
        verify(audit).record(eq("finance"), eq("PAY_RULE_APPLIED"), eq("CoachPayRule"), isNull(), anyString());
    }

    @Test
    void calculateForSession_perClass_returnsFlatFee() {
        Long actor = actingAs(users, Role.FINANCE);
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(completedSession(coach, 4)));

        BigDecimal pay = service.calculateForSession(actor, PayRuleType.PER_CLASS, new BigDecimal("40"), SESSION_ID);

        assertThat(pay).isEqualByComparingTo("40.00");
    }

    @Test
    void calculateForSession_sessionNotCompleted_throwsNotEligible() {
        Long actor = actingAs(users, Role.FINANCE);
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(session(coach, NOW.plusDays(1), 10)));

        assertThrows(SessionNotEligibleException.class, () ->
                service.calculateForSession(actor, PayRuleType.PER_CLASS, new BigDecimal("40"), SESSION_ID));
    }

    @Test
    void calculateForSession_attendanceNotConfirmed_throwsNotEligible() {
        Long actor = actingAs(users, Role.FINANCE);
        ClassSession session = session(coach, NOW.minusDays(1), 10);
        session.markCompleted();
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(session));

        SessionNotEligibleException error = assertThrows(SessionNotEligibleException.class, () ->
                service.calculateForSession(actor, PayRuleType.PER_ATTENDEE, new BigDecimal("3"), SESSION_ID));

        assertThat(error.getMessage()).contains("Attendance is not confirmed");
    }

    @Test
    void calculateForSession_byReceptionist_throwsUnauthorized() {
        Long actor = actingAs(users, Role.RECEPTIONIST);

        assertThrows(UnauthorizedActionException.class, () ->
                service.calculateForSession(actor, PayRuleType.PER_CLASS, new BigDecimal("40"), SESSION_ID));
    }

    @Test
    void calculateForSession_zeroRate_throwsInvalidPaymentRule() {
        Long actor = actingAs(users, Role.FINANCE);

        assertThrows(InvalidPaymentRuleException.class, () ->
                service.calculateForSession(actor, PayRuleType.PER_ATTENDEE, BigDecimal.ZERO, SESSION_ID));
    }

    @Test
    void calculateForCoach_totalsEligibleSessionsAndExplainsIneligibleOnes() {
        // Arrange: one paid session (12 attendees), one still scheduled, one cancelled
        Long actor = actingAs(users, Role.FINANCE);
        ClassSession paid = completedSession(coach, 12);
        ClassSession scheduled = session(coach, NOW.plusHours(3), 10);
        ClassSession cancelled = session(coach, NOW.plusHours(6), 10);
        cancelled.cancel();
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach));
        when(sessions.findByCoachAndStartBetweenOrderByStartAsc(eq(coach), any(), any()))
                .thenReturn(List.of(paid, scheduled, cancelled));

        // Act
        CoachPayReport report = service.calculateForCoach(actor, PayRuleType.PER_ATTENDEE, new BigDecimal("3"),
                COACH_ID, TODAY.minusDays(7), TODAY);

        // Assert
        assertThat(report.total()).isEqualByComparingTo("36.00");
        assertThat(report.lines()).extracting(CoachPayLine::eligible).containsExactly(true, false, false);
        assertThat(report.lines()).extracting(CoachPayLine::reason)
                .containsExactly("", "Session is not completed yet", "Session was cancelled");
    }

    @Test
    void calculateForCoach_fromAfterTo_throwsInvalidRequest() {
        Long actor = actingAs(users, Role.FINANCE);

        assertThrows(InvalidRequestException.class, () -> service.calculateForCoach(actor,
                PayRuleType.PER_CLASS, BigDecimal.TEN, COACH_ID, TODAY, TODAY.minusDays(1)));
    }
}
