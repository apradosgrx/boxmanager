package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.InvoiceRepository;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.NotificationLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Business rule 4: a reminder to every booked member (who has not switched reminders off) when their class starts
 * within 24 hours; plus one e-mail when a plan is about to end and one for each overdue invoice.
 * Runs on a schedule; there is also a manual trigger for the demo. Each reminder is sent once.
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    private static final int PLAN_WARNING_DAYS = 7;
    private static final int DUE_SOON_DAYS = 2;

    private final ClassSessionRepository sessions;
    private final BookingRepository bookings;
    private final MemberRepository members;
    private final InvoiceRepository invoices;
    private final NotificationLogRepository notifications;
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;

    public ReminderService(ClassSessionRepository sessions, BookingRepository bookings, MemberRepository members,
                           InvoiceRepository invoices, NotificationLogRepository notifications,
                           NotificationSender notifier,
                           AccessControl access, Clock clock) {
        this.sessions = sessions;
        this.bookings = bookings;
        this.members = members;
        this.invoices = invoices;
        this.notifications = notifications;
        this.notifier = notifier;
        this.access = access;
        this.clock = clock;
    }

    @Scheduled(fixedRateString = "${boxmanager.reminders.rate-ms:900000}",
            initialDelayString = "${boxmanager.reminders.initial-delay-ms:60000}")
    @Transactional
    public void scheduledReminders() {
        int sent = sendDueReminders();
        if (sent > 0) {
            log.info("Scheduled job sent {} class reminder(s)", sent);
        }
    }

    /** Manual trigger for the demo. Returns how many reminders were sent. */
    @Transactional
    public int sendRemindersNow(Long actorId) {
        access.require(actorId, Role.RECEPTIONIST, Role.SYS_ADMIN);
        return sendDueReminders();
    }

    int sendDueReminders() {
        LocalDateTime now = LocalDateTime.now(clock);
        int sent = 0;
        for (ClassSession session : sessions.findByStatusAndStartBetween(SessionStatus.SCHEDULED, now, now.plusHours(24))) {
            String message = "Reminder: your " + session.getType() + " class (session " + session.getId()
                    + ") starts at " + session.getStart() + " in " + session.getRoom();
            for (Booking booking : bookings.findBySessionAndStatus(session, BookingStatus.BOOKED)) {
                if (booking.getMember().isRemindersEnabled() && sendOnce(booking.getMember(),
                        NotificationSender.CHANNEL_REMINDER, message)) {
                    sent++;
                }
            }
        }
        return sent + sendPlanAndInvoiceReminders(now.toLocalDate());
    }

    /** Plans that end within a week and invoices that are overdue: one e-mail each, sent once. */
    private int sendPlanAndInvoiceReminders(LocalDate today) {
        int sent = 0;
        for (Member member : members.findAll()) {
            Membership membership = member.getMembership();
            if (membership != null && !membership.isExpiredOn(today)
                    && !membership.getEndDate().isAfter(today.plusDays(PLAN_WARNING_DAYS))
                    && sendOnce(member, NotificationSender.CHANNEL_PLAN_EXPIRING, "Your " + membership.getPlan().getName()
                    + " plan ends on " + membership.getEndDate() + ". Renew it in \"My plan\" to keep booking classes.")) {
                sent++;
            }
        }
        for (Invoice invoice : invoices.findAll()) {
            if (!invoice.isOverdue(today) && invoice.outstanding().signum() > 0
                    && !invoice.getDueDate().isAfter(today.plusDays(DUE_SOON_DAYS))
                    && sendOnce(invoice.getMember(), NotificationSender.CHANNEL_INVOICE_DUE_SOON, "Invoice "
                    + invoice.getCode() + " (" + invoice.outstanding() + " EUR outstanding) is due on "
                    + invoice.getDueDate() + ". Pay it in \"My invoices\" so you can keep booking classes.")) {
                sent++;
            }
            if (invoice.isOverdue(today) && sendOnce(invoice.getMember(), NotificationSender.CHANNEL_INVOICE_OVERDUE,
                    "Invoice " + invoice.getCode() + " (" + invoice.outstanding() + " EUR outstanding) was due on "
                            + invoice.getDueDate() + ". Until it is paid you cannot book new classes. Pay it in "
                            + "\"My invoices\".")) {
                sent++;
            }
        }
        return sent;
    }

    /** Sends the message unless this exact message was already sent to this member. */
    private boolean sendOnce(Member member, String channel, String message) {
        if (notifications.existsByRecipientAndChannelAndMessage(member, channel, message)) {
            return false;
        }
        notifier.send(member, channel, message);
        return true;
    }
}
