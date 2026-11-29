package com.boxmanager.service;

import com.boxmanager.exception.BookingNotFoundException;
import com.boxmanager.exception.MemberNotFoundException;
import com.boxmanager.exception.OverdueBalanceException;
import com.boxmanager.exception.QuotaExceededException;
import com.boxmanager.exception.SessionConflictException;
import com.boxmanager.exception.SessionFullException;
import com.boxmanager.exception.SessionNotFoundException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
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
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Business rules 2 and 3: booking (quota, overdue check, capped waitlist, safe last spot) and
 * cancellation (late fee, credit refund, waitlist promotion), plus attendance.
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
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final BigDecimal lateCancelFee;
    private final int waitlistCap;

    public BookingService(BookingRepository bookings, ClassSessionRepository sessions, MemberRepository members,
                          InvoiceService invoiceService, NotificationSender notifier, AccessControl access,
                          Clock clock, TransactionTemplate tx,
                          @Value("${boxmanager.late-cancel-fee:5.00}") BigDecimal lateCancelFee,
                          @Value("${boxmanager.waitlist-cap:5}") int waitlistCap) {
        if (waitlistCap < 0) {
            throw new IllegalArgumentException("boxmanager.waitlist-cap must not be negative");
        }
        this.bookings = bookings;
        this.sessions = sessions;
        this.members = members;
        this.invoiceService = invoiceService;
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
     * If two people race for the last spot, the loser's optimistic lock fails; we retry once,
     * and if it fails again the member is waitlisted.
     */
    public Booking bookClass(Long actorId, Long memberId, Long sessionId) {
        access.require(actorId, Role.RECEPTIONIST);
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
        requireCanBook(member);

        LocalDateTime now = LocalDateTime.now(clock);
        if (mayTakeSpot && !session.isFull()) {
            session.reserveSpot();
            member.getMembership().consumeCredit();
            sessions.saveAndFlush(session); // version check happens here
            return bookings.save(Booking.confirmed(member, session, now));
        }
        long waiting = bookings.countBySessionAndStatus(session, BookingStatus.WAITLISTED);
        if (waiting >= waitlistCap) {
            throw new SessionFullException("Session " + sessionId + " is full and its waitlist is full ("
                    + waitlistCap + " people waiting)");
        }
        return bookings.save(Booking.waitlisted(member, session, (int) waiting + 1, now));
    }

    private void requireCanBook(Member member) {
        Membership membership = member.getMembership();
        if (membership == null) {
            throw new QuotaExceededException(member.getFullName() + " has no membership");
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

    private boolean canBook(Member member) {
        Membership membership = member.getMembership();
        return membership != null && !membership.isFrozen() && membership.hasQuotaLeft()
                && !invoiceService.hasOverdueInvoice(member);
    }

    /**
     * Cancels a booking. A BOOKED cancellation less than 12 h before start keeps the credit and
     * creates a late-cancel invoice; otherwise the credit is refunded. Then the first waitlisted
     * member who can book is promoted and notified; members who cannot book are skipped.
     */
    @Transactional
    public CancellationResult cancelBooking(Long actorId, Long bookingId) {
        AppUser actor = access.require(actorId, Role.RECEPTIONIST);
        Booking booking = findBooking(bookingId);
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
                lateFee = Optional.of(invoiceService.createInvoice(actor.getUsername(), booking.getMember(),
                        lateCancelFee, "late cancellation of session " + session.getId()));
            } else {
                refundCredit(booking.getMember());
            }
        }
        Optional<Booking> promoted = promoteFirstEligible(session);
        renumberWaitlist(session);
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

    private Optional<Booking> promoteFirstEligible(ClassSession session) {
        if (session.getStatus() != SessionStatus.SCHEDULED || session.isFull()) {
            return Optional.empty();
        }
        for (Booking candidate : waitlist(session)) {
            Member member = candidate.getMember();
            if (!canBook(member)) {
                log.info("Skipping waitlisted member {} for session {}: no quota or overdue invoice",
                        member.getMemberCode(), session.getId());
                continue;
            }
            candidate.promoteFromWaitlist();
            session.reserveSpot();
            member.getMembership().consumeCredit();
            notifier.send(member, NotificationSender.CHANNEL_WAITLIST_PROMOTION,
                    "Good news " + member.getFirstName() + ": a spot opened up and you are now booked for the "
                            + session.getType() + " class on " + session.getStart());
            return Optional.of(candidate);
        }
        return Optional.empty();
    }

    private void renumberWaitlist(ClassSession session) {
        List<Booking> remaining = waitlist(session);
        for (int i = 0; i < remaining.size(); i++) {
            remaining.get(i).moveToWaitlistPosition(i + 1);
        }
    }

    private List<Booking> waitlist(ClassSession session) {
        return bookings.findBySessionAndStatusOrderByWaitlistPositionAsc(session, BookingStatus.WAITLISTED)
                .stream()
                .filter(b -> b.getStatus() == BookingStatus.WAITLISTED)
                .toList();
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
        AppUser actor = requireCoachFor(actorId, booking.getSession());
        applyNoShow(actor, booking);
        return booking;
    }

    private void applyNoShow(AppUser actor, Booking booking) {
        try {
            booking.markNoShow();
        } catch (IllegalStateException e) {
            throw new SessionConflictException("Only booked members can be marked as no-show");
        }
        invoiceService.createInvoice(actor.getUsername(), booking.getMember(), lateCancelFee,
                "no-show for session " + booking.getSession().getId());
    }

    /**
     * Completes the session and confirms attendance. Members still BOOKED are marked NO_SHOW.
     * After this the session is eligible for coach pay.
     */
    @Transactional
    public ClassSession confirmAttendance(Long actorId, Long sessionId) {
        ClassSession session = findSession(sessionId);
        AppUser actor = requireCoachFor(actorId, session);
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

    private AppUser requireCoachFor(Long actorId, ClassSession session) {
        AppUser actor = access.require(actorId, Role.HYROX_COACH, Role.STRENGTH_COACH);
        Optional<Specialty> specialty = AccessControl.coachSpecialty(actor.getRole());
        if (specialty.isEmpty() || specialty.get() != session.getType()) {
            throw new UnauthorizedActionException("A " + actor.getRole() + " cannot manage "
                    + session.getType() + " classes");
        }
        return actor;
    }

    @Transactional(readOnly = true)
    public List<Booking> listForSession(Long actorId, Long sessionId) {
        access.requireActor(actorId);
        return bookings.findBySession(findSession(sessionId));
    }

    @Transactional(readOnly = true)
    public List<Booking> listForMember(Long actorId, Long memberId) {
        access.requireActor(actorId);
        Member member = members.findById(memberId)
                .orElseThrow(() -> new MemberNotFoundException("Member not found: " + memberId));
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
