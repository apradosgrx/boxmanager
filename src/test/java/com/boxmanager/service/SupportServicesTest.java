package com.boxmanager.service;

import com.boxmanager.exception.MemberNotFoundException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Member;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.AppUserRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.NotificationLogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static com.boxmanager.service.Fixtures.NOW;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.session;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests for the smaller services: members, access, reminders, notifications and the dashboard. */
@ExtendWith(MockitoExtension.class)
class SupportServicesTest {

    @Mock private MemberRepository members;
    @Mock private AppUserRepository users;
    @Mock private ClassSessionRepository sessions;
    @Mock private BookingRepository bookings;
    @Mock private NotificationLogRepository notificationLogs;
    @Mock private NotificationSender notifier;
    @Mock private InvoiceService invoiceService;

    @Test
    void register_assignsNextMemberCode() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        when(members.count()).thenReturn(3L);
        when(members.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Member member = new MemberService(members, new AccessControl(users))
                .register(actor, "Eva", "Park", "eva@boxmanager.test", "600111222");

        assertThat(member.getMemberCode()).isEqualTo("MEM-0004");
    }

    @Test
    void register_byFinance_throwsUnauthorized() {
        Long actor = actingAs(users, Role.FINANCE);
        MemberService service = new MemberService(members, new AccessControl(users));

        assertThrows(UnauthorizedActionException.class,
                () -> service.register(actor, "Eva", "Park", "eva@boxmanager.test", null));
    }

    @Test
    void getMember_unknownId_throwsMemberNotFound() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        MemberService service = new MemberService(members, new AccessControl(users));

        assertThrows(MemberNotFoundException.class, () -> service.get(actor, 404L));
    }

    @Test
    void requireActor_unknownOrMissingUser_throwsUnauthorized() {
        AccessControl access = new AccessControl(users);

        assertThrows(UnauthorizedActionException.class, () -> access.requireActor(55L));
        assertThrows(UnauthorizedActionException.class, () -> access.requireActor(null));
    }

    @Test
    void sendRemindersNow_sendsOncePerBookedMemberAndSkipsAlreadyReminded() {
        // Arrange: a class tomorrow morning with two booked members; Ana was already reminded
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusHours(20), 10);
        Member ana = member("Ana", unlimited());
        Member eva = member("Eva", unlimited());
        when(sessions.findByStatusAndStartBetween(eq(SessionStatus.SCHEDULED), any(), any())).thenReturn(List.of(session));
        when(bookings.findBySessionAndStatus(session, BookingStatus.BOOKED))
                .thenReturn(List.of(Booking.confirmed(ana, session, NOW), Booking.confirmed(eva, session, NOW)));
        when(notificationLogs.existsByRecipientAndChannelAndMessage(eq(ana), eq(NotificationSender.CHANNEL_REMINDER), anyString()))
                .thenReturn(true);
        ReminderService service = new ReminderService(sessions, bookings, notificationLogs, notifier,
                new AccessControl(users), Fixtures.clock());

        // Act
        int sent = service.sendRemindersNow(actor);

        // Assert
        assertThat(sent).isEqualTo(1);
        verify(notifier, times(1)).send(eq(eva), eq(NotificationSender.CHANNEL_REMINDER), anyString());
    }

    @Test
    void sendRemindersNow_byFinance_throwsUnauthorized() {
        Long actor = actingAs(users, Role.FINANCE);
        ReminderService service = new ReminderService(sessions, bookings, notificationLogs, notifier,
                new AccessControl(users), Fixtures.clock());

        assertThrows(UnauthorizedActionException.class, () -> service.sendRemindersNow(actor));
    }

    @Test
    void consoleNotificationSender_storesNotificationLogRow() {
        ConsoleNotificationSender sender = new ConsoleNotificationSender(notificationLogs, Fixtures.clock());
        Member eva = member("Eva", unlimited());

        sender.send(eva, NotificationSender.CHANNEL_WAITLIST_PROMOTION, "You got a spot");

        ArgumentCaptor<NotificationLog> saved = ArgumentCaptor.forClass(NotificationLog.class);
        verify(notificationLogs).save(saved.capture());
        assertThat(saved.getValue().getRecipient()).isSameAs(eva);
        assertThat(saved.getValue().getSentAt()).isEqualTo(NOW);
    }

    @Test
    void dashboardSummary_countsMembersWaitlistsAndOutstanding() {
        // Arrange: two people waiting for the same scheduled class
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession full = session(coach(Specialty.HYROX), NOW.plusHours(4), 1);
        when(members.count()).thenReturn(4L);
        when(sessions.findByStartBetweenOrderByStartAsc(any(), any())).thenReturn(List.of(full));
        when(bookings.findByStatusIn(any())).thenReturn(List.of(
                Booking.waitlisted(member("Ana", unlimited()), full, 1, NOW),
                Booking.waitlisted(member("Eva", unlimited()), full, 2, NOW)));
        when(invoiceService.outstandingTotal()).thenReturn(new BigDecimal("65.00"));
        DashboardService service = new DashboardService(members, sessions, bookings, invoiceService,
                new AccessControl(users), Fixtures.clock());

        // Act
        DashboardSummary summary = service.summary(actor);

        // Assert
        assertThat(summary.memberCount()).isEqualTo(4);
        assertThat(summary.todaySessions()).containsExactly(full);
        assertThat(summary.waitlistedMembers()).isEqualTo(2);
        assertThat(summary.outstandingTotal()).isEqualByComparingTo("65.00");
    }
}
