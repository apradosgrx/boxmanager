package com.boxmanager.service;

import com.boxmanager.model.Member;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.repository.NotificationLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

/** "Sends" a notification by logging it and saving a {@link NotificationLog} row. */
@Component
public class ConsoleNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(ConsoleNotificationSender.class);

    private final NotificationLogRepository logs;
    private final Clock clock;

    public ConsoleNotificationSender(NotificationLogRepository logs, Clock clock) {
        this.logs = logs;
        this.clock = clock;
    }

    @Override
    public void send(Member recipient, String channel, String message) {
        log.info("[{}] to {}: {}", channel, recipient, message); // recipient.toString(): code, name, email
        logs.save(new NotificationLog(recipient, channel, message, LocalDateTime.now(clock)));
    }
}
