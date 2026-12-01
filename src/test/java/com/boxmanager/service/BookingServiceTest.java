package com.boxmanager.service;

import com.boxmanager.exception.MemberNotFoundException;
import com.boxmanager.exception.OverdueBalanceException;
import com.boxmanager.exception.QuotaExceededException;
import com.boxmanager.model.Membership;
import com.boxmanager.exception.SessionConflictException;
import com.boxmanager.exception.SessionFullException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.PersonRepository;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.contains;
import static com.boxmanager.service.Fixtures.NOW;
import static com.boxmanager.service.Fixtures.TODAY;
import static com.boxmanager.service.Fixtures.actingAs;
import static com.boxmanager.service.Fixtures.classPack;
import static com.boxmanager.service.Fixtures.coach;
import static com.boxmanager.service.Fixtures.member;
import static com.boxmanager.service.Fixtures.memberWithoutMembership;
import static com.boxmanager.service.Fixtures.session;
import static com.boxmanager.service.Fixtures.unlimited;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import com.boxmanager.repository.InvoiceRepository;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long SESSION_ID = 2L;
    private static final Long BOOKING_ID = 7L;
    private static final BigDecimal FEE = new BigDecimal("5.00");
    private static final int WAITLIST_CAP = 5;

    @Mock private BookingRepository bookings;
    @Mock private ClassSessionRepository sessions;
    @Mock private MemberRepository members;
    @Mock private InvoiceService invoiceService;
    @Mock private NotificationSender notifier;
    @Mock private InvoiceRepository invoiceRepository;
    @Mock private PersonRepository users;
    @Mock private TransactionTemplate tx;

    private BookingService service;

    @BeforeEach
    void setUp() {
        WaitlistService waitlist = new WaitlistService(bookings, invoiceRepository, notifier, Fixtures.clock());
        service = new BookingService(bookings, sessions, members, invoiceService, waitlist, notifier,
                new AccessControl(users), Fixtures.clock(), tx, FEE, WAITLIST_CAP);
    }

    /** Runs the TransactionTemplate callback directly, as if a real transaction wrapped it. */
    private static Object runCallback(org.mockito.invocation.InvocationOnMock invocation) {
        TransactionCallback<?> callback = invocation.getArgument(0);
        return callback.doInTransaction(null);
    }

    private void transactionsRunInline() {
        when(tx.execute(any())).thenAnswer(BookingServiceTest::runCallback);
    }

    private void savedBookingsAreReturned() {
        when(bookings.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void found(Member member, ClassSession session) {
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member));
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(session));
    }

    // ---------- booking ----------

    @Test
    void bookClass_confirmsBookingAndConsumesCreditWhenSpotsLeft() {
        // Arrange
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", classPack(10));
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        found(member, session);
        transactionsRunInline();
        savedBookingsAreReturned();

        // Act
        Booking booking = service.bookClass(actor, MEMBER_ID, SESSION_ID);

        // Assert
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(session.getBookedCount()).isEqualTo(1);
        assertThat(member.getMembership().getClassesUsed()).isEqualTo(1);
        verify(sessions).saveAndFlush(session);
    }

    @Test
    void bookClass_waitlistsMemberWhenSessionFull() {
        // Arrange: capacity 1, already taken, 2 people already waiting
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 1);
        session.reserveSpot();
        found(member, session);
        transactionsRunInline();
        savedBookingsAreReturned();
        when(bookings.countBySessionAndStatus(session, BookingStatus.WAITLISTED)).thenReturn(2L);

        // Act
        Booking booking = service.bookClass(actor, MEMBER_ID, SESSION_ID);

        // Assert
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.WAITLISTED);
        assertThat(booking.getWaitlistPosition()).isEqualTo(3);
        assertThat(member.getMembership().getClassesUsed()).isZero();
    }

    @Test
    void bookClass_throwsSessionFullWhenSessionAndWaitlistAreFull() {
        // Arrange: capacity 1 taken, and 5 people (the cap) already waiting
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 1);
        session.reserveSpot();
        found(member("Luis", unlimited()), session);
        transactionsRunInline();
        when(bookings.countBySessionAndStatus(session, BookingStatus.WAITLISTED)).thenReturn((long) WAITLIST_CAP);

        // Act
        SessionFullException error = assertThrows(SessionFullException.class,
                () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));

        // Assert
        assertThat(error.getMessage()).contains("waitlist is full");
        verify(bookings, never()).save(any());
    }

    @Test
    void bookClass_throwsQuotaExceededWhenNoCreditsLeft() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", classPack(1));
        member.getMembership().consumeCredit();
        found(member, session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        transactionsRunInline();

        assertThrows(QuotaExceededException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    @Test
    void bookClass_throwsQuotaExceededWhenMembershipFrozen() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        member.getMembership().freeze();
        found(member, session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        transactionsRunInline();

        assertThrows(QuotaExceededException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    @Test
    void bookClass_throwsOverdueBalanceWhenMemberHasOverdueInvoice() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        found(member, session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        transactionsRunInline();
        when(invoiceService.hasOverdueInvoice(member)).thenReturn(true);

        OverdueBalanceException error = assertThrows(OverdueBalanceException.class,
                () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));

        assertThat(error.getMessage()).contains("overdue invoice");
    }

    @Test
    void bookClass_throwsConflictWhenAlreadyBooked() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        found(member, session);
        transactionsRunInline();
        when(bookings.findBySessionAndMemberAndStatusIn(eq(session), eq(member), any()))
                .thenReturn(List.of(Booking.confirmed(member, session, NOW)));

        assertThrows(SessionConflictException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    @Test
    void bookClass_throwsConflictWhenSessionCancelled() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        session.cancel();
        found(member("Luis", unlimited()), session);
        transactionsRunInline();

        assertThrows(SessionConflictException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    @Test
    void bookClass_throwsMemberNotFoundForUnknownMember() {
        Long actor = actingAs(users, Role.RECEPTIONIST);

        assertThrows(MemberNotFoundException.class, () -> service.bookClass(actor, 999L, SESSION_ID));
    }

    @Test
    void bookClass_byFinanceUser_throwsUnauthorized() {
        Long actor = actingAs(users, Role.FINANCE);
        when(members.findById(MEMBER_ID)).thenReturn(Optional.of(member("Luis", unlimited())));

        assertThrows(UnauthorizedActionException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
        verifyNoInteractions(tx);
    }

    @Test
    void bookClass_retriesOnceAfterOptimisticLockConflictAndConfirms() {
        // Arrange: the first attempt loses the race, the retry succeeds
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        found(member, session);
        savedBookingsAreReturned();
        when(tx.execute(any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(ClassSession.class, SESSION_ID))
                .thenAnswer(BookingServiceTest::runCallback);

        // Act
        Booking booking = service.bookClass(actor, MEMBER_ID, SESSION_ID);

        // Assert
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void bookClass_waitlistsMemberAfterTwoOptimisticLockConflicts() {
        // Arrange: both attempts lose the race, so the third run must waitlist even if a spot looks free
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        found(member, session);
        savedBookingsAreReturned();
        ObjectOptimisticLockingFailureException conflict =
                new ObjectOptimisticLockingFailureException(ClassSession.class, SESSION_ID);
        when(tx.execute(any()))
                .thenThrow(conflict)
                .thenThrow(conflict)
                .thenAnswer(BookingServiceTest::runCallback);

        // Act
        Booking booking = service.bookClass(actor, MEMBER_ID, SESSION_ID);

        // Assert
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.WAITLISTED);
        assertThat(session.getBookedCount()).isZero();
    }

    // ---------- cancellation ----------

    @Test
    void cancelBooking_lessThan12HoursBefore_keepsCreditAndCreatesLateFeeInvoice() {
        // Arrange: class starts in 2 hours
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", classPack(10));
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusHours(2), 5);
        session.reserveSpot();
        member.getMembership().consumeCredit();
        Booking booking = Booking.confirmed(member, session, NOW.minusDays(1));
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(booking));
        Invoice fee = new Invoice("INV-00001", member, FEE, TODAY, TODAY.plusDays(14));
        when(invoiceService.createInvoice(eq("receptionist"), eq(member), eq(FEE), anyString())).thenReturn(fee);

        // Act
        CancellationResult result = service.cancelBooking(actor, BOOKING_ID);

        // Assert
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(result.lateFeeInvoice()).contains(fee);
        assertThat(member.getMembership().getClassesUsed()).isEqualTo(1);
        assertThat(session.getBookedCount()).isZero();
    }

    @Test
    void cancelBooking_moreThan12HoursBefore_refundsCreditWithoutFee() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", classPack(10));
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(2), 5);
        session.reserveSpot();
        member.getMembership().consumeCredit();
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(Booking.confirmed(member, session, NOW)));

        CancellationResult result = service.cancelBooking(actor, BOOKING_ID);

        assertThat(result.lateFeeInvoice()).isEmpty();
        assertThat(member.getMembership().getClassesUsed()).isZero();
        verify(invoiceService, never()).createInvoice(anyString(), any(), any(), anyString());
    }

    @Test
    void cancelBooking_promotesFirstEligibleWaitlistedMemberAndSkipsOthers() {
        // Arrange: full class (1 spot); waitlist = [member with overdue invoice, eligible member]
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(2), 1);
        Member booked = member("Ana", unlimited());
        session.reserveSpot();
        Booking cancelled = Booking.confirmed(booked, session, NOW.minusDays(1));
        Member overdue = member("Olga", unlimited());
        Member eligible = member("Eva", unlimited());
        Booking first = Booking.waitlisted(overdue, session, 1, NOW);
        Booking second = Booking.waitlisted(eligible, session, 2, NOW);
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(cancelled));
        when(bookings.findBySessionAndStatusOrderByWaitlistPositionAsc(session, BookingStatus.WAITLISTED))
                .thenReturn(List.of(first, second));
        Invoice unpaid = new Invoice("INV-00099", overdue, new BigDecimal("90.00"),
                NOW.toLocalDate().minusDays(30), NOW.toLocalDate().minusDays(16));
        when(invoiceRepository.findByMemberOrderByIssueDateDesc(overdue)).thenReturn(List.of(unpaid));

        // Act
        CancellationResult result = service.cancelBooking(actor, BOOKING_ID);

        // Assert
        assertThat(result.promoted()).contains(second);
        assertThat(second.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(first.getStatus()).isEqualTo(BookingStatus.WAITLISTED);
        assertThat(first.getWaitlistPosition()).isEqualTo(1);
        assertThat(session.getBookedCount()).isEqualTo(1);
        assertThat(eligible.getMembership().getClassesUsed()).isEqualTo(1);
        verify(notifier).send(eq(eligible), eq(NotificationSender.CHANNEL_WAITLIST_PROMOTION), anyString());
    }

    @Test
    void cancelBooking_waitlistedBookingDoesNotReleaseSpot() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(2), 1);
        session.reserveSpot();
        Booking waiting = Booking.waitlisted(member("Eva", unlimited()), session, 1, NOW);
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(waiting));

        CancellationResult result = service.cancelBooking(actor, BOOKING_ID);

        assertThat(waiting.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(session.getBookedCount()).isEqualTo(1);
        assertThat(result.promoted()).isEmpty();
    }

    // ---------- attendance ----------

    @Test
    void markAttended_byCoachOfOtherSpecialty_throwsUnauthorized() {
        Long actor = actingAs(users, Role.STRENGTH_COACH);
        ClassSession hyroxSession = session(coach(Specialty.HYROX), NOW, 10);
        when(bookings.findById(BOOKING_ID))
                .thenReturn(Optional.of(Booking.confirmed(member("Luis", unlimited()), hyroxSession, NOW)));

        assertThrows(UnauthorizedActionException.class, () -> service.markAttended(actor, BOOKING_ID));
    }

    @Test
    void markNoShow_keepsCreditAndChargesLateFee() {
        Long actor = actingAs(users, Role.HYROX_COACH);
        Member member = member("Luis", classPack(10));
        member.getMembership().consumeCredit();
        Booking booking = Booking.confirmed(member, session(coach(Specialty.HYROX), NOW, 10), NOW.minusDays(1));
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(booking));

        service.markNoShow(actor, BOOKING_ID);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
        assertThat(member.getMembership().getClassesUsed()).isEqualTo(1);
        verify(invoiceService).createInvoice(eq("hyrox_coach"), eq(member), eq(FEE), anyString());
    }

    @Test
    void confirmAttendance_completesSessionAndMarksRemainingBookedAsNoShow() {
        // Arrange: 3 booked; 2 already marked ATTENDED, 1 still BOOKED
        Long actor = actingAs(users, Role.HYROX_COACH);
        ClassSession session = session(coach(Specialty.HYROX), NOW.minusHours(2), 10);
        for (int i = 0; i < 3; i++) {
            session.reserveSpot();
        }
        Booking stillBooked = Booking.confirmed(member("Luis", unlimited()), session, NOW.minusDays(1));
        when(sessions.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(bookings.findBySessionAndStatus(session, BookingStatus.BOOKED)).thenReturn(List.of(stillBooked));
        when(bookings.countBySessionAndStatus(session, BookingStatus.ATTENDED)).thenReturn(2L);

        // Act
        service.confirmAttendance(actor, SESSION_ID);

        // Assert
        assertThat(session.getStatus()).isEqualTo(SessionStatus.COMPLETED);
        assertThat(session.isAttendanceConfirmed()).isTrue();
        assertThat(session.getAttendedCount()).isEqualTo(2);
        assertThat(stillBooked.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
    }

    // ---------- plan dates ----------

    @Test
    void bookClass_throwsQuotaExceededWhenThePlanHasEnded() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = memberWithoutMembership("Luis");
        member.setMembership(new Membership(unlimited(), NOW.toLocalDate().minusMonths(2),
                NOW.toLocalDate().minusMonths(1)));
        found(member, session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        transactionsRunInline();

        assertThrows(QuotaExceededException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    @Test
    void bookClass_throwsQuotaExceededWhenTheClassIsAfterThePlanEnds() {
        // the sample membership ends on June 30; the class is on July 2
        Long actor = actingAs(users, Role.RECEPTIONIST);
        found(member("Luis", unlimited()), session(coach(Specialty.HYROX), NOW.plusDays(17), 10));
        transactionsRunInline();

        assertThrows(QuotaExceededException.class, () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    // ---------- e-mails ----------

    @Test
    void bookClass_sendsAConfirmationWithACalendarFile() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 10);
        found(member, session);
        transactionsRunInline();
        savedBookingsAreReturned();

        service.bookClass(actor, MEMBER_ID, SESSION_ID);

        verify(notifier).send(eq(member), eq(NotificationSender.CHANNEL_BOOKING_CONFIRMED), contains("You are booked"),
                eq("class.ics"), contains("BEGIN:VEVENT"));
    }

    @Test
    void bookClass_onAFullClass_sendsTheWaitlistEmail() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", unlimited());
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(1), 1);
        session.reserveSpot();
        found(member, session);
        transactionsRunInline();
        savedBookingsAreReturned();

        service.bookClass(actor, MEMBER_ID, SESSION_ID);

        verify(notifier).send(eq(member), eq(NotificationSender.CHANNEL_WAITLIST_JOINED), contains("number 1"),
                eq("class.ics"), contains("TENTATIVE"));
    }

    @Test
    void cancelBooking_sendsACancellationEmail() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member member = member("Luis", classPack(10));
        ClassSession session = session(coach(Specialty.HYROX), NOW.plusDays(2), 5);
        session.reserveSpot();
        member.getMembership().consumeCredit();
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(Booking.confirmed(member, session, NOW)));

        service.cancelBooking(actor, BOOKING_ID);

        verify(notifier).send(eq(member), eq(NotificationSender.CHANNEL_BOOKING_CANCELLED), contains("credit was refunded"));
    }

    // ---------- the waiver ----------

    @Test
    void bookClass_withoutAcceptedWaiver_throwsWaiverRequired() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        found(Fixtures.memberWithoutWaiver("Luis", unlimited()), session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        transactionsRunInline();

        assertThrows(com.boxmanager.exception.WaiverRequiredException.class,
                () -> service.bookClass(actor, MEMBER_ID, SESSION_ID));
    }

    @Test
    void bookClass_afterThePaperWaiverIsRecorded_works() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Member luis = Fixtures.memberWithoutWaiver("Luis", unlimited());
        luis.signWaiver(NOW, com.boxmanager.model.Waiver.CHANNEL_PAPER, true);
        found(luis, session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        transactionsRunInline();
        savedBookingsAreReturned();

        assertThat(service.bookClass(actor, MEMBER_ID, SESSION_ID).getStatus()).isEqualTo(BookingStatus.BOOKED);
    }

    // ---------- front-desk check-in ----------

    private Booking bookedBooking(ClassSession session) {
        Member member = member("Luis", unlimited());
        session.reserveSpot();
        Booking booking = Booking.confirmed(member, session, NOW.minusDays(1));
        when(bookings.findById(BOOKING_ID)).thenReturn(Optional.of(booking));
        return booking;
    }

    @Test
    void checkIn_onTheDayOfTheClass_marksTheClientAsArrived() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        Booking booking = bookedBooking(session(coach(Specialty.HYROX), NOW.plusHours(2), 10)); // today 10:00

        Booking result = service.checkIn(actor, BOOKING_ID);

        assertThat(result.getStatus()).isEqualTo(BookingStatus.ATTENDED);
        assertThat(result).isSameAs(booking);
    }

    @Test
    void checkIn_beforeTheDayOfTheClass_orAfterItIsOver_isRefused() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        bookedBooking(session(coach(Specialty.HYROX), NOW.plusDays(1), 10));
        assertThrows(SessionConflictException.class, () -> service.checkIn(actor, BOOKING_ID));

        bookedBooking(session(coach(Specialty.HYROX), NOW.minusHours(3), 10)); // ended 2 hours ago
        assertThrows(SessionConflictException.class, () -> service.checkIn(actor, BOOKING_ID));
    }

    @Test
    void checkIn_aCancelledClass_orAnAlreadyArrivedClient_isRefused() {
        Long actor = actingAs(users, Role.RECEPTIONIST);
        ClassSession cancelled = session(coach(Specialty.HYROX), NOW.plusHours(2), 10);
        bookedBooking(cancelled);
        cancelled.cancel();
        assertThrows(SessionConflictException.class, () -> service.checkIn(actor, BOOKING_ID));

        Booking arrived = bookedBooking(session(coach(Specialty.HYROX), NOW.plusHours(2), 10));
        arrived.markAttended();
        assertThrows(SessionConflictException.class, () -> service.checkIn(actor, BOOKING_ID));
    }

    @Test
    void checkIn_byAClientOrACoachOrFinance_throwsUnauthorized() {
        for (Role role : new Role[]{Role.CLIENT, Role.HYROX_COACH, Role.STRENGTH_COACH, Role.FINANCE, Role.SYS_ADMIN}) {
            Long actor = actingAs(users, role);
            assertThrows(UnauthorizedActionException.class, () -> service.checkIn(actor, BOOKING_ID), role.name());
        }
    }

    @Test
    void checkIn_unknownBooking_throwsBookingNotFound() {
        Long actor = actingAs(users, Role.RECEPTIONIST);

        assertThrows(com.boxmanager.exception.BookingNotFoundException.class, () -> service.checkIn(actor, 404L));
    }
}
