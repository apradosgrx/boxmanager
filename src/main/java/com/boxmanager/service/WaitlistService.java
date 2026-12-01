package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.InvoiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves people from a session's waitlist into the class whenever there is a free spot (business rule 3).
 *
 * <p>The waitlist is served in order. A waiting member who cannot book right now (no plan, frozen plan,
 * no credits left or an overdue invoice) is skipped but keeps their place, and the next one gets the spot.
 * The waitlist is filled:
 * <ul>
 *   <li>when a booking is cancelled ({@link BookingService#cancelBooking}),</li>
 *   <li>before a new booking takes a free spot, so nobody can jump ahead of the queue
 *       ({@link BookingService#bookClass}),</li>
 *   <li>when a skipped member can book again: an invoice is paid, a plan is sold or upgraded, or a
 *       membership is unfrozen ({@link #retryFor}),</li>
 *   <li>when a client is deleted and their booked spots become free.</li>
 * </ul>
 * It needs no role check: it is only called by other services after they have checked the actor.
 */
@Service
@Transactional
public class WaitlistService {

    private static final Logger log = LoggerFactory.getLogger(WaitlistService.class);

    private final BookingRepository bookings;
    private final InvoiceRepository invoices;
    private final NotificationSender notifier;
    private final Clock clock;

    public WaitlistService(BookingRepository bookings, InvoiceRepository invoices, NotificationSender notifier,
                           Clock clock) {
        this.bookings = bookings;
        this.invoices = invoices;
        this.notifier = notifier;
        this.clock = clock;
    }

    /**
     * Promotes waitlisted members, first in line first, while the session has free spots, and renumbers
     * whoever is still waiting (1, 2, 3, ...). Returns the bookings that were promoted, in order.
     */
    public List<Booking> fillOpenSpots(ClassSession session) {
        List<Booking> promoted = new ArrayList<>();
        if (session.getStatus() == SessionStatus.SCHEDULED) {
            for (Booking candidate : waitlist(session)) {
                if (session.isFull()) {
                    break;
                }
                Member member = candidate.getMember();
                if (!canBook(member)) {
                    log.info("Skipping waitlisted member {} for session {}: cannot book right now (no credits, "
                            + "frozen plan or overdue invoice)", member.getMemberCode(), session.getId());
                    continue;
                }
                candidate.promoteFromWaitlist();
                session.reserveSpot();
                member.getMembership().consumeCredit();
                notifier.send(member, NotificationSender.CHANNEL_WAITLIST_PROMOTION,
                        "Good news " + member.getFirstName() + ": a spot opened up and you are now booked for the "
                                + session.getType() + " class on " + session.getStart());
                promoted.add(candidate);
            }
        }
        renumber(session);
        return promoted;
    }

    /**
     * Something changed that may let {@code member} book again (an invoice was paid, a plan was sold or
     * upgraded, the membership was unfrozen). Every session where they are waiting is filled again, in
     * queue order, so the people ahead of them still come first.
     */
    public List<Booking> retryFor(Member member) {
        List<Booking> promoted = new ArrayList<>();
        for (Booking waiting : bookings.findByMemberOrderByBookedAtDesc(member)) {
            if (waiting.getStatus() == BookingStatus.WAITLISTED) {
                promoted.addAll(fillOpenSpots(waiting.getSession()));
            }
        }
        return promoted;
    }

    /** True when the member could take a spot now: plan with credits, not frozen, no overdue invoice. */
    @Transactional(readOnly = true)
    public boolean canBook(Member member) {
        return member.hasSignedCurrentWaiver()
                && member.canBookClasses()
                && !member.getMembership().isExpiredOn(LocalDate.now(clock))
                && !Invoice.anyOverdue(invoices.findByMemberOrderByIssueDateDesc(member), LocalDate.now(clock));
    }

    /** The people still waiting for the session, first in line first. */
    @Transactional(readOnly = true)
    public List<Booking> waitlist(ClassSession session) {
        return bookings.findBySessionAndStatusOrderByWaitlistPositionAsc(session, BookingStatus.WAITLISTED)
                .stream()
                .filter(b -> b.getStatus() == BookingStatus.WAITLISTED)
                .toList();
    }

    private void renumber(ClassSession session) {
        List<Booking> remaining = waitlist(session);
        for (int i = 0; i < remaining.size(); i++) {
            remaining.get(i).moveToWaitlistPosition(i + 1);
        }
    }
}
