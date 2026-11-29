package com.boxmanager.service;

import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.NotificationLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Business rule 4: a reminder to every booked member when their class starts within 24 hours.
 * Runs on a schedule; there is also a manual trigger for the demo. Each reminder is sent once.
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    private final ClassSessionRepository sessions;
    private final BookingRepository bookings;
    private final NotificationLogRepository notifications;
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;

    public ReminderService(ClassSessionRepository sessions, BookingRepository bookings,
                           NotificationLogRepository notifications, NotificationSender notifier,
                           AccessControl access, Clock clock) {
        this.sessions = sessions;
        this.bookings = bookings;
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
                if (!notifications.existsByRecipientAndChannelAndMessage(
                        booking.getMember(), NotificationSender.CHANNEL_REMINDER, message)) {
                    notifier.send(booking.getMember(), NotificationSender.CHANNEL_REMINDER, message);
                    sent++;
                }
            }
        }
        return sent;
    }
}
