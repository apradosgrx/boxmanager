package com.boxmanager.service;

import com.boxmanager.model.Member;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.repository.NotificationLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * "Sends" a notification three ways: it is logged, saved as a {@link NotificationLog} row (the client sees it
 * under "My e-mails"), and written as an e-mail file by the {@link EmailOutbox}.
 */
@Component
public class ConsoleNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(ConsoleNotificationSender.class);

    private static final Map<String, String> SUBJECTS = Map.ofEntries(
            Map.entry(CHANNEL_WELCOME, "Welcome to BoxManager"),
            Map.entry(CHANNEL_BOOKING_CONFIRMED, "Your class is booked"),
            Map.entry(CHANNEL_WAITLIST_JOINED, "You are on the waitlist"),
            Map.entry(CHANNEL_WAITLIST_PROMOTION, "A spot opened up: you are booked"),
            Map.entry(CHANNEL_BOOKING_CANCELLED, "Your booking was cancelled"),
            Map.entry(CHANNEL_SESSION_CANCELLED, "Your class was cancelled"),
            Map.entry(CHANNEL_REMINDER, "Reminder: your class starts soon"),
            Map.entry(CHANNEL_INVOICE_ISSUED, "New invoice"),
            Map.entry(CHANNEL_INVOICE_OVERDUE, "Your invoice is overdue"),
            Map.entry(CHANNEL_PAYMENT_RECEIVED, "Payment received"),
            Map.entry(CHANNEL_PLAN_EXPIRING, "Your plan ends soon"),
            Map.entry(CHANNEL_PASSWORD_RESET, "Reset your BoxManager password"),
            Map.entry(CHANNEL_MEMBERSHIP_CANCELLED, "Your membership will end"),
            Map.entry(CHANNEL_PLAN_RENEWED, "Your plan was renewed"),
            Map.entry(CHANNEL_INVOICE_DUE_SOON, "An invoice is due soon"));

    private final NotificationLogRepository logs;
    private final EmailOutbox outbox;
    private final Clock clock;

    public ConsoleNotificationSender(NotificationLogRepository logs, EmailOutbox outbox, Clock clock) {
        this.logs = logs;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    public void send(Member recipient, String channel, String message) {
        send(recipient, channel, message, null, null);
    }

    @Override
    public void send(Member recipient, String channel, String message, String attachmentName, String attachment) {
        // A password-reset link is a secret: only the e-mail itself holds it. The log (which the receptionist and
        // the administrator can read) just says that it was sent.
        String logged = CHANNEL_PASSWORD_RESET.equals(channel)
                ? "A link to reset your password was e-mailed to you." : message;
        log.info("[{}] to {}: {}", channel, recipient, logged); // recipient.toString(): code, name, email
        logs.save(new NotificationLog(recipient, channel, logged, LocalDateTime.now(clock)));
        String body = "Hi " + recipient.getFirstName() + ",\n\n" + message + "\n\nSee you at the box!\nBoxManager";
        outbox.deliver(recipient.getEmail(), SUBJECTS.getOrDefault(channel, "BoxManager notification"), body,
                attachmentName, attachment);
    }
}
