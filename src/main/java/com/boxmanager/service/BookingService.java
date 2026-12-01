package com.boxmanager.service;

import com.boxmanager.exception.BookingNotFoundException;
import com.boxmanager.exception.MemberNotFoundException;
import com.boxmanager.exception.OverdueBalanceException;
import com.boxmanager.exception.QuotaExceededException;
import com.boxmanager.exception.SessionConflictException;
import com.boxmanager.exception.SessionFullException;
import com.boxmanager.exception.SessionNotFoundException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.exception.WaiverRequiredException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.MemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Business rules 2 and 3: booking (quota, overdue check, capped waitlist, safe last spot) and
 * cancellation (late fee, credit refund, waitlist promotion through {@link WaitlistService}), plus attendance.
 *
 * <p>Who may book or cancel is decided by {@link Person#canBookFor}: a receptionist for anyone, a client
 * only for themself. Who may take attendance is decided by {@link Person#canManage}: the coach of the
 * class type.
 *
 * <p>{@link #bookClass} is deliberately NOT annotated with @Transactional. Each attempt runs in
 * its own transaction through {@link TransactionTemplate}, so when the optimistic lock on the
 * session fails we can start a fresh transaction for the retry.
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final Duration LATE_CANCEL_WINDOW = Duration.ofHours(12);
    private static final Set<BookingStatus> ACTIVE = EnumSet.of(BookingStatus.BOOKED, BookingStatus.WAITLISTED);

    private final BookingRepository bookings;
    private final ClassSessionRepository sessions;
    private final MemberRepository members;
    private final InvoiceService invoiceService;
    private final WaitlistService waitlist;
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final BigDecimal lateCancelFee;
    private final int waitlistCap;

    public BookingService(BookingRepository bookings, ClassSessionRepository sessions, MemberRepository members,
                          InvoiceService invoiceService, WaitlistService waitlist, NotificationSender notifier,
                          AccessControl access, Clock clock, TransactionTemplate tx,
                          @Value("${boxmanager.late-cancel-fee:5.00}") BigDecimal lateCancelFee,
                          @Value("${boxmanager.waitlist-cap:5}") int waitlistCap) {
        if (waitlistCap < 0) {
            throw new IllegalArgumentException("boxmanager.waitlist-cap must not be negative");
        }
        this.bookings = bookings;
        this.sessions = sessions;
        this.members = members;
        this.invoiceService = invoiceService;
        this.waitlist = waitlist;
        this.notifier = notifier;
        this.access = access;
        this.clock = clock;
        this.tx = tx;
        this.lateCancelFee = lateCancelFee;
        this.waitlistCap = waitlistCap;
    }

    /**
     * Books a member into a session. If the session is full the booking is WAITLISTED; if the
     * waitlist has also reached {@code boxmanager.waitlist-cap}, SessionFullException is thrown.
     * People already on the waitlist get free spots first, so a new booking never jumps the queue.
     * If two people race for the last spot, the loser's optimistic lock fails; we retry once,
     * and if it fails again the member is waitlisted.
     */
    public Booking bookClass(Long actorId, Long memberId, Long sessionId) {
        Person actor = access.requireActor(actorId);
        Member target = members.findById(memberId)
                .orElseThrow(() -> new MemberNotFoundException("Member not found: " + memberId));
        requireCanBookFor(actor, target);
        try {
            return tx.execute(status -> attemptBooking(memberId, sessionId, true));
        } catch (OptimisticLockingFailureException firstConflict) {
            log.warn("Concurrent booking on session {}; retrying once for member {}", sessionId, memberId);
            try {
                return tx.execute(status -> attemptBooking(memberId, sessionId, true));
            } catch (OptimisticLockingFailureException secondConflict) {
                log.warn("Second conflict on session {}; waitlisting member {}", sessionId, memberId);
                return tx.execute(status -> attemptBooking(memberId, sessionId, false));
            }
        }
    }

    private Booking attemptBooking(Long memberId, Long sessionId, boolean mayTakeSpot) {
        Member member = members.findById(memberId)
                .orElseThrow(() -> new MemberNotFoundException("Member not found: " + memberId));
        ClassSession session = findSession(sessionId);
        if (session.getStatus() != SessionStatus.SCHEDULED) {
            throw new SessionConflictException("Session " + sessionId + " is not open for booking");
        }
        if (!bookings.findBySessionAndMemberAndStatusIn(session, member, ACTIVE).isEmpty()) {
            throw new SessionConflictException(member.getFullName() + " is already booked or waitlisted for this session");
        }
        requireCanBook(member, session);

        LocalDateTime now = LocalDateTime.now(clock);
        waitlist.fillOpenSpots(session); // people already waiting come first
        if (mayTakeSpot && !session.isFull()) {
            session.reserveSpot();
            member.getMembership().consumeCredit();
            sessions.saveAndFlush(session); // version check happens here
            Booking confirmed = bookings.save(Booking.confirmed(member, session, now));
            notifyBooked(confirmed);
            return confirmed;
        }
        long waiting = bookings.countBySessionAndStatus(session, BookingStatus.WAITLISTED);
        if (waiting >= waitlistCap) {
            throw new SessionFullException("Session " + sessionId + " is full and its waitlist is full ("
                    + waitlistCap + " people waiting)");
        }
        Booking waitlisted = bookings.save(Booking.waitlisted(member, session, (int) waiting + 1, now));
        notifier.send(member, NotificationSender.CHANNEL_WAITLIST_JOINED, "The " + session.getType() + " class on "
                + session.getStart() + " is full. You are number " + waitlisted.getWaitlistPosition()
                + " on the waitlist. If a spot opens up we book you in automatically and e-mail you.",
                "class.ics", CalendarFile.of(List.of(waitlisted), now));
        return waitlisted;
    }

    /** Confirmation e-mail with the class details and a calendar file ("sync" to the client's own calendar). */
    private void notifyBooked(Booking booking) {
        ClassSession session = booking.getSession();
        notifier.send(booking.getMember(), NotificationSender.CHANNEL_BOOKING_CONFIRMED,
                "You are booked for the " + session.getType() + " class on " + session.getStart() + " ("
                        + session.getDurationMinutes() + " min) in " + session.getRoom() + " with "
                        + session.getCoach().getFullName() + ". You can cancel for free until "
                        + LATE_CANCEL_WINDOW.toHours() + " hours before the start; after that the credit is kept and a "
                        + lateCancelFee + " EUR fee applies. The attached calendar file adds the class to your calendar.",
                "class.ics", CalendarFile.of(List.of(booking), LocalDateTime.now(clock)));
    }

    private void requireCanBook(Member member, ClassSession session) {
        if (!member.hasSignedCurrentWaiver()) {
            throw new WaiverRequiredException(member.getFullName() + " has not accepted the liability waiver yet. "
                    + "It must be accepted before the first class (in the client's account, or on paper at the front desk)");
        }
        Membership membership = member.getMembership();
        if (membership == null) {
            throw new QuotaExceededException(member.getFullName() + " has no membership");
        }
        LocalDate today = LocalDate.now(clock);
        if (membership.isExpiredOn(today)) {
            throw new QuotaExceededException(member.getFullName() + "'s plan ended on " + membership.getEndDate()
                    + ": a new plan is needed");
        }
        if (session.getStart().toLocalDate().isAfter(membership.getEndDate())) {
            throw new QuotaExceededException(member.getFullName() + "'s plan ends on " + membership.getEndDate()
                    + ", before this class: renew the plan to book it");
        }
        if (membership.isFrozen()) {
            throw new QuotaExceededException(member.getFullName() + "'s membership is frozen");
        }
        if (!membership.hasQuotaLeft()) {
            throw new QuotaExceededException(member.getFullName() + " has no class credits left");
        }
        if (invoiceService.hasOverdueInvoice(member)) {
            throw new OverdueBalanceException(member.getFullName() + " has an overdue invoice");
        }
    }

    private static void requireCanBookFor(Person actor, Member member) {
        if (!actor.canBookFor(member)) {
            throw new UnauthorizedActionException("Role " + actor.getRole() + " is not allowed to book or cancel for "
                    + member.getFullName());
        }
    }

    /**
     * Cancels a booking. A BOOKED cancellation less than 12 h before start keeps the credit and
     * creates a late-cancel invoice; otherwise the credit is refunded. Then the first waitlisted
     * member who can book is promoted and notified; members who cannot book are skipped.
     */
    @Transactional
    public CancellationResult cancelBooking(Long actorId, Long bookingId) {
        Person actor = access.requireActor(actorId);
        Booking booking = findBooking(bookingId);
        requireCanBookFor(actor, booking.getMember());
        ClassSession session = booking.getSession();
        BookingStatus previous = booking.getStatus();
        try {
            booking.cancel();
        } catch (IllegalStateException e) {
            throw new SessionConflictException("Only booked or waitlisted bookings can be cancelled");
        }

        Optional<Invoice> lateFee = Optional.empty();
        if (previous == BookingStatus.BOOKED) {
            session.releaseSpot();
            if (isLateCancellation(session)) {
                lateFee = Optional.of(invoiceService.createInvoice(actor.getAuditName(), booking.getMember(),
                        lateCancelFee, "late cancellation of session " + session.getId()));
            } else {
                refundCredit(booking.getMember());
            }
        }
        notifier.send(booking.getMember(), NotificationSender.CHANNEL_BOOKING_CANCELLED,
                previous == BookingStatus.WAITLISTED
                        ? "You left the waitlist of the " + session.getType() + " class on " + session.getStart() + "."
                        : "Your booking for the " + session.getType() + " class on " + session.getStart()
                        + " was cancelled. " + (lateFee.isPresent()
                        ? "It was less than " + LATE_CANCEL_WINDOW.toHours() + " hours before the start, so the credit "
                        + "is kept and a " + lateFee.get().getAmount() + " EUR fee was invoiced."
                        : "Your credit was refunded."));
        Optional<Booking> promoted = waitlist.fillOpenSpots(session).stream().findFirst();
        return new CancellationResult(booking, lateFee, promoted);
    }

    private boolean isLateCancellation(ClassSession session) {
        Duration untilStart = Duration.between(LocalDateTime.now(clock), session.getStart());
        return untilStart.compareTo(LATE_CANCEL_WINDOW) < 0;
    }

    private static void refundCredit(Member member) {
        Membership membership = member.getMembership();
        if (membership != null) {
            membership.refundCredit();
        }
    }

    /**
     * Frees everything a client still holds before the client is deleted: booked spots are released
     * (and offered to the waitlist), waitlist places are given up. No fees are charged.
     */
    @Transactional
    public void releaseAllFor(Member member) {
        for (Booking booking : bookings.findByMemberOrderByBookedAtDesc(member)) {
            BookingStatus previous = booking.getStatus();
            if (!ACTIVE.contains(previous)) {
                continue;
            }
            booking.cancel();
            ClassSession session = booking.getSession();
            if (previous == BookingStatus.BOOKED) {
                session.releaseSpot();
            }
            waitlist.fillOpenSpots(session);
        }
    }

    /**
     * The front desk checks a client in when they arrive: the booking becomes ATTENDED. Only on the day of the
     * class, only while it is still scheduled and not over. (A coach can still mark attendance in the class.)
     */
    @Transactional
    public Booking checkIn(Long actorId, Long bookingId) {
        access.require(actorId, Role.RECEPTIONIST);
        Booking booking = findBooking(bookingId);
        ClassSession session = booking.getSession();
        LocalDateTime now = LocalDateTime.now(clock);
        if (session.getStatus() != SessionStatus.SCHEDULED) {
            throw new SessionConflictException("Check-in is only possible for a scheduled class");
        }
        if (!session.getStart().toLocalDate().equals(now.toLocalDate())) {
            throw new SessionConflictException("Check-in opens on the day of the class (" + session.getStart().toLocalDate() + ")");
        }
        if (now.isAfter(session.getEnd())) {
            throw new SessionConflictException("The class is already over");
        }
        try {
            booking.markAttended();
        } catch (IllegalStateException e) {
            throw new SessionConflictException("Only booked members can be checked in");
        }
        return booking;
    }

    @Transactional
    public Booking markAttended(Long actorId, Long bookingId) {
        Booking booking = findBooking(bookingId);
        requireCoachFor(actorId, booking.getSession());
        try {
            booking.markAttended();
        } catch (IllegalStateException e) {
            throw new SessionConflictException("Only booked members can be marked as attended");
        }
        return booking;
    }

    /** A no-show keeps the credit used and gets the late-cancel fee, like a late cancellation. */
    @Transactional
    public Booking markNoShow(Long actorId, Long bookingId) {
        Booking booking = findBooking(bookingId);
        Person actor = requireCoachFor(actorId, booking.getSession());
        applyNoShow(actor, booking);
        return booking;
    }

    private void applyNoShow(Person actor, Booking booking) {
        try {
            booking.markNoShow();
        } catch (IllegalStateException e) {
            throw new SessionConflictException("Only booked members can be marked as no-show");
        }
        invoiceService.createInvoice(actor.getAuditName(), booking.getMember(), lateCancelFee,
                "no-show for session " + booking.getSession().getId());
    }

    /**
     * Completes the session and confirms attendance. Members still BOOKED are marked NO_SHOW.
     * After this the session is eligible for coach pay.
     */
    @Transactional
    public ClassSession confirmAttendance(Long actorId, Long sessionId) {
        ClassSession session = findSession(sessionId);
        Person actor = requireCoachFor(actorId, session);
        if (session.isAttendanceConfirmed()) {
            throw new SessionConflictException("Attendance is already confirmed for session " + sessionId);
        }
        if (session.getStatus() == SessionStatus.CANCELLED) {
            throw new SessionConflictException("A cancelled session cannot be confirmed");
        }
        if (session.getStatus() == SessionStatus.SCHEDULED) {
            session.markCompleted();
        }
        for (Booking booking : bookings.findBySessionAndStatus(session, BookingStatus.BOOKED)) {
            applyNoShow(actor, booking);
        }
        int attended = (int) bookings.countBySessionAndStatus(session, BookingStatus.ATTENDED);
        session.confirmAttendance(attended);
        return session;
    }

    private Person requireCoachFor(Long actorId, ClassSession session) {
        Person actor = access.require(actorId, Role.HYROX_COACH, Role.STRENGTH_COACH);
        if (!actor.canManage(session)) {
            throw new UnauthorizedActionException("A " + actor.getRole() + " cannot manage "
                    + session.getType() + " classes");
        }
        return actor;
    }

    @Transactional(readOnly = true)
    public List<Booking> listForSession(Long actorId, Long sessionId) {
        access.requireStaff(actorId); // the list shows other people's names
        return bookings.findBySession(findSession(sessionId));
    }

    @Transactional(readOnly = true)
    public List<Booking> listForMember(Long actorId, Long memberId) {
        Person actor = access.requireActor(actorId);
        Member member = members.findById(memberId)
                .orElseThrow(() -> new MemberNotFoundException("Member not found: " + memberId));
        access.requireCanView(actor, member);
        return bookings.findByMemberOrderByBookedAtDesc(member);
    }

    private ClassSession findSession(Long sessionId) {
        return sessions.findById(sessionId)
                .orElseThrow(() -> new SessionNotFoundException("Session not found: " + sessionId));
    }

    private Booking findBooking(Long bookingId) {
        return bookings.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException("Booking not found: " + bookingId));
    }
}
