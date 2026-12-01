package com.boxmanager.service;

import com.boxmanager.model.Membership;
import com.boxmanager.model.Invoice;
import com.boxmanager.exception.InvalidRequestException;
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
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.NotificationLogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static com.boxmanager.service.Fixtures.TODAY;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.contains;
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
import java.util.Optional;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Tests for the smaller services: members, access, reminders, notifications and the dashboard. */
@ExtendWith(MockitoExtension.class)
class SupportServicesTest {

    @Mock private MemberRepository members;
    @Mock private PersonRepository users;
    @Mock private ClassSessionRepository sessions;
    @Mock private BookingRepository bookings;
    @Mock private NotificationLogRepository notificationLogs;
    @Mock private NotificationSender notifier;
    @Mock private InvoiceRepository invoiceRepository;
    @Mock private InvoiceService invoiceService;

    @Test
    void register_assignsNextMemberCode() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        when(members.findHighestMemberCode()).thenReturn(Optional.of("MEM-0003"));
        when(members.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Member member = new MemberService(members, users, new BCryptPasswordEncoder(4), org.mockito.Mockito.mock(NotificationSender.class), new AccessControl(users), Fixtures.clock())
                .register(actor, "Eva", "Park", "eva@boxmanager.test", "600111222");

        assertThat(member.getMemberCode()).isEqualTo("MEM-0004");
    }

    @Test
    void register_byFinance_throwsUnauthorized() {
        Long actor = actingAs(users, Role.FINANCE);
        MemberService service = new MemberService(members, users, new BCryptPasswordEncoder(4), org.mockito.Mockito.mock(NotificationSender.class), new AccessControl(users), Fixtures.clock());

        assertThrows(UnauthorizedActionException.class,
                () -> service.register(actor, "Eva", "Park", "eva@boxmanager.test", null));
    }

    @Test
    void getMember_unknownId_throwsMemberNotFound() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        MemberService service = new MemberService(members, users, new BCryptPasswordEncoder(4), org.mockito.Mockito.mock(NotificationSender.class), new AccessControl(users), Fixtures.clock());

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
        ReminderService service = new ReminderService(sessions, bookings, members, invoiceRepository, notificationLogs, notifier,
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
        ReminderService service = new ReminderService(sessions, bookings, members, invoiceRepository, notificationLogs, notifier,
                new AccessControl(users), Fixtures.clock());

        assertThrows(UnauthorizedActionException.class, () -> service.sendRemindersNow(actor));
    }

    @Test
    void consoleNotificationSender_storesNotificationLogRow() {
        ConsoleNotificationSender sender = new ConsoleNotificationSender(notificationLogs, new EmailOutbox(false, "unused", Fixtures.clock()), Fixtures.clock());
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

    // ---------- more reminders and e-mails ----------

    private ReminderService reminders() {
        return new ReminderService(sessions, bookings, members, invoiceRepository, notificationLogs, notifier,
                new AccessControl(users), Fixtures.clock());
    }

    @Test
    void sendRemindersNow_skipsAMemberWhoSwitchedRemindersOff() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusHours(20), 10);
        Member quiet = member("Quiet", unlimited());
        quiet.setRemindersEnabled(false);
        when(sessions.findByStatusAndStartBetween(eq(SessionStatus.SCHEDULED), any(), any())).thenReturn(List.of(session));
        when(bookings.findBySessionAndStatus(session, BookingStatus.BOOKED))
                .thenReturn(List.of(Booking.confirmed(quiet, session, NOW)));

        assertThat(reminders().sendRemindersNow(actor)).isZero();
        verify(notifier, never()).send(any(), anyString(), anyString());
    }

    @Test
    void sendRemindersNow_warnsOnceWhenAPlanEndsWithinAWeek() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member eva = member("Eva", unlimited());
        eva.setMembership(new Membership(unlimited(), TODAY.minusDays(27), TODAY.plusDays(3)));
        Member far = member("Far", unlimited()); // plan ends in 15 days: no warning yet
        when(members.findAll()).thenReturn(List.of(eva, far));

        assertThat(reminders().sendRemindersNow(actor)).isEqualTo(1);

        verify(notifier).send(eq(eva), eq(NotificationSender.CHANNEL_PLAN_EXPIRING), contains("Renew it"));
        when(notificationLogs.existsByRecipientAndChannelAndMessage(eq(eva), eq(NotificationSender.CHANNEL_PLAN_EXPIRING),
                anyString())).thenReturn(true);
        assertThat(reminders().sendRemindersNow(actor)).isZero(); // already warned
    }

    @Test
    void sendRemindersNow_mailsAnOverdueInvoiceOnce() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member sofia = member("Sofia", unlimited());
        Invoice overdue = new Invoice("INV-00009", sofia, new BigDecimal("90.00"), TODAY.minusDays(30), TODAY.minusDays(16));
        Invoice paid = new Invoice("INV-00010", sofia, new BigDecimal("20.00"), TODAY.minusDays(30), TODAY.minusDays(16));
        paid.recordPayment(new BigDecimal("20.00"), TODAY.minusDays(20));
        when(invoiceRepository.findAll()).thenReturn(List.of(overdue, paid));

        assertThat(reminders().sendRemindersNow(actor)).isEqualTo(1);

        verify(notifier).send(eq(sofia), eq(NotificationSender.CHANNEL_INVOICE_OVERDUE), contains("INV-00009"));
    }

    @Test
    void signUp_sendsAWelcomeEmail() {
        NotificationSender mail = org.mockito.Mockito.mock(NotificationSender.class);
        when(members.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));
        MemberService service = new MemberService(members, users, new BCryptPasswordEncoder(4), mail, new AccessControl(users), Fixtures.clock());

        Member eva = service.signUp("Eva", "Park", "eva@boxmanager.test", null, "eva@boxmanager.test", "long-enough-1");

        verify(mail).send(eq(eva), eq(NotificationSender.CHANNEL_WELCOME), contains("Welcome to BoxManager"));
    }

    @Test
    void signUp_withShortPasswordOrEmailAlreadyRegistered_isRefused() {
        MemberService service = new MemberService(members, users, new BCryptPasswordEncoder(4),
                org.mockito.Mockito.mock(NotificationSender.class), new AccessControl(users), Fixtures.clock());

        assertThrows(InvalidRequestException.class,
                () -> service.signUp("Eva", "Park", "eva@boxmanager.test", null, "eva@boxmanager.test", "short"));
        when(users.existsByEmailIgnoreCase("taken@boxmanager.test")).thenReturn(true);
        assertThrows(InvalidRequestException.class,
                () -> service.signUp("Eva", "Park", "taken@boxmanager.test", null, "taken@boxmanager.test", "long-enough-1"));
    }

    @Test
    void passwordsOfEmojisThatAreTooLongInBytes_areRefusedByEveryWayOfChoosingOne() {
        String emojis = "\uD83D\uDCAA".repeat(30); // 30 characters but 120 bytes: BCrypt would throw
        MemberService service = new MemberService(members, users, new BCryptPasswordEncoder(4),
                org.mockito.Mockito.mock(NotificationSender.class), new AccessControl(users), Fixtures.clock());

        assertThrows(InvalidRequestException.class,
                () -> service.signUp("Eva", "Park", "eva@boxmanager.test", null, "eva@boxmanager.test", emojis));
        assertThrows(InvalidRequestException.class, () -> MemberService.requireValidPassword(emojis));
    }

    // ---------- waiver and consent ----------

    private MemberService memberService() {
        return new MemberService(members, users, new BCryptPasswordEncoder(4),
                org.mockito.Mockito.mock(NotificationSender.class), new AccessControl(users), Fixtures.clock());
    }

    @Test
    void signUp_withAcceptedTerms_recordsWaiverAndConsent_withoutThemNeither() {
        when(members.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Member accepted = memberService().signUp("Eva", "Park", "eva@boxmanager.test", null, "eva@boxmanager.test",
                "long-enough-1", true);
        Member notAccepted = memberService().signUp("Ana", "Ruiz", "ana@boxmanager.test", null, "ana@boxmanager.test",
                "long-enough-1");

        assertThat(accepted.hasSignedCurrentWaiver()).isTrue();
        assertThat(accepted.getWaiverChannel()).isEqualTo("online");
        assertThat(accepted.getPrivacyConsentAt()).isEqualTo(NOW);
        assertThat(notAccepted.hasSignedCurrentWaiver()).isFalse();
    }

    @Test
    void acceptWaiver_byTheClientThemself_signsOnline() {
        Member eva = member("Eva", unlimited());
        when(users.findById(Fixtures.ACTOR_ID)).thenReturn(Optional.of(eva));
        when(members.findById(eva.getId())).thenReturn(Optional.of(eva));
        when(members.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Member signed = memberService().acceptWaiver(Fixtures.ACTOR_ID);

        assertThat(signed.hasSignedCurrentWaiver()).isTrue();
    }

    @Test
    void recordPaperWaiver_byReceptionist_works_byFinance_isRefused() {
        Member eva = Fixtures.memberWithoutWaiver("Eva", unlimited());
        when(members.findById(7L)).thenReturn(Optional.of(eva));
        when(members.save(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));
        Long reception = actingAs(users, Role.RECEPTIONIST);

        Member signed = memberService().recordPaperWaiver(reception, 7L);

        assertThat(signed.getWaiverChannel()).isEqualTo("paper, recorded by reception");
        Long finance = actingAs(users, Role.FINANCE);
        assertThrows(UnauthorizedActionException.class, () -> memberService().recordPaperWaiver(finance, 7L));
    }

    @Test
    void anOlderWaiverVersion_nolongerCounts() {
        Member eva = member("Eva", unlimited());
        org.springframework.test.util.ReflectionTestUtils.setField(eva, "waiverVersion", "2020-01");

        assertThat(eva.hasSignedCurrentWaiver()).isFalse();
    }

    @Test
    void sendRemindersNow_warnsOnceBeforeAnInvoiceIsDue_butNotWhenItIsFarAwayOrPaid() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member eva = member("Eva", unlimited());
        Invoice dueSoon = new Invoice("INV-00020", eva, new BigDecimal("90.00"), TODAY.minusDays(12), TODAY.plusDays(2));
        Invoice farAway = new Invoice("INV-00021", eva, new BigDecimal("90.00"), TODAY, TODAY.plusDays(14));
        Invoice paid = new Invoice("INV-00022", eva, new BigDecimal("20.00"), TODAY.minusDays(12), TODAY.plusDays(2));
        paid.recordPayment(new BigDecimal("20.00"), TODAY);
        when(invoiceRepository.findAll()).thenReturn(List.of(dueSoon, farAway, paid));

        assertThat(reminders().sendRemindersNow(actor)).isEqualTo(1);

        verify(notifier).send(eq(eva), eq(NotificationSender.CHANNEL_INVOICE_DUE_SOON), contains("INV-00020"));
    }
}
