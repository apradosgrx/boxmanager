package com.boxmanager.service;

import com.boxmanager.exception.SessionConflictException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Member;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.boxmanager.service.Fixtures.NOW;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.classPack;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    private static final Long COACH_ID = 1L;
    private static final LocalDateTime NINE = LocalDateTime.of(2026, 6, 16, 9, 0);

    @Mock private ClassSessionRepository sessions;
    @Mock private CoachRepository coaches;
    @Mock private BookingRepository bookings;
    @Mock private NotificationSender notifier;
    @Mock private AppUserRepository users;

    private ScheduleService service;

    @BeforeEach
    void setUp() {
        service = new ScheduleService(sessions, coaches, bookings, notifier, new AccessControl(users), Fixtures.clock());
    }

    private void nearbySessions(Coach coach, String room, ClassSession... existing) {
        when(sessions.findConflictCandidates(eq(coach), eq(room), eq(SessionStatus.SCHEDULED), any(), any()))
                .thenReturn(List.of(existing));
    }

    @Test
    void createSession_coachAlreadyTeachingAtThatTime_throwsConflict() {
        // Arrange: coach teaches 9:00-10:00 in Room B; new class at 9:30 in Room A
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Coach coach = coach(Specialty.HYROX);
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach));
        nearbySessions(coach, "Room A", new ClassSession(Specialty.HYROX, coach, "Room B", NINE, 60, 10));

        // Act
        SessionConflictException error = assertThrows(SessionConflictException.class, () ->
                service.createSession(actor, Specialty.HYROX, COACH_ID, "Room A", NINE.plusMinutes(30), 60, 10));

        // Assert
        assertThat(error.getMessage()).contains("already teaching");
        verify(sessions, never()).save(any());
    }

    @Test
    void createSession_roomAlreadyInUse_throwsConflict() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Coach coach = coach(Specialty.HYROX);
        Coach otherCoach = coach(Specialty.HYROX);
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach));
        nearbySessions(coach, "Room A", new ClassSession(Specialty.HYROX, otherCoach, "Room A", NINE, 60, 10));

        SessionConflictException error = assertThrows(SessionConflictException.class, () ->
                service.createSession(actor, Specialty.HYROX, COACH_ID, "Room A", NINE.plusMinutes(15), 45, 10));

        assertThat(error.getMessage()).contains("Room A is already in use");
    }

    @Test
    void createSession_coachSpecialtyDiffersFromClassType_throwsConflict() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach(Specialty.STRENGTH)));

        assertThrows(SessionConflictException.class, () ->
                service.createSession(actor, Specialty.HYROX, COACH_ID, "Room A", NINE, 60, 10));
        verify(sessions, never()).save(any());
    }

    @Test
    void createSession_backToBackWithExistingSession_isSaved() {
        // Arrange: existing class ends at 10:00, new one starts at 10:00
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Coach coach = coach(Specialty.HYROX);
        when(coaches.findById(COACH_ID)).thenReturn(Optional.of(coach));
        nearbySessions(coach, "Room A", new ClassSession(Specialty.HYROX, coach, "Room A", NINE, 60, 10));
        when(sessions.save(any(ClassSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        ClassSession created = service.createSession(actor, Specialty.HYROX, COACH_ID, "Room A",
                NINE.plusHours(1), 60, 12);

        // Assert
        assertThat(created.getCapacity()).isEqualTo(12);
        assertThat(created.getStatus()).isEqualTo(SessionStatus.SCHEDULED);
    }

    @Test
    void createSession_byCoach_throwsUnauthorized() {
        Long actor = actingAs(users, Role.HYROX_COACH);

        assertThrows(UnauthorizedActionException.class, () ->
                service.createSession(actor, Specialty.HYROX, COACH_ID, "Room A", NINE, 60, 10));
    }

    @Test
    void cancelSession_refundsBookedMembersAndNotifiesThem() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = Fixtures.session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        session.reserveSpot();
        Member member = member("Luis", classPack(10));
        member.getMembership().consumeCredit();
        Booking booking = Booking.confirmed(member, session, NOW);
        when(sessions.findById(5L)).thenReturn(Optional.of(session));
        when(bookings.findBySession(session)).thenReturn(List.of(booking));

        service.cancelSession(actor, 5L);

        assertThat(session.getStatus()).isEqualTo(SessionStatus.CANCELLED);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(member.getMembership().getClassesUsed()).isZero();
        verify(notifier).send(eq(member), eq(NotificationSender.CHANNEL_SESSION_CANCELLED), anyString());
    }
}
