package com.boxmanager.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * "Sends" e-mails by writing each one as a text file in a folder (default {@code data/outbox}). Anybody can
 * open the folder and read exactly what a client would receive; an attachment (a calendar file) is saved next
 * to the message. A real mail server is not used: that would need an extra library that is not part of the
 * course. Turn the folder off with {@code boxmanager.mail.outbox.enabled=false}.
 */
@Component
public class EmailOutbox {

    private static final Logger log = LoggerFactory.getLogger(EmailOutbox.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    static final String FROM = "BoxManager <no-reply@boxmanager.test>";

    private final boolean enabled;
    private final Path folder;
    private final Clock clock;
    private final AtomicInteger sequence = new AtomicInteger();

    public EmailOutbox(@Value("${boxmanager.mail.outbox.enabled:true}") boolean enabled,
                       @Value("${boxmanager.mail.outbox.path:data/outbox}") String path, Clock clock) {
        this.enabled = enabled;
        this.folder = Path.of(path);
        this.clock = clock;
    }

    /** Writes one e-mail file (and the attachment, when there is one). A failure is logged, never thrown. */
    public void deliver(String to, String subject, String body, String attachmentName, String attachment) {
        if (!enabled) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        String name = STAMP.format(now) + "-" + sequence.incrementAndGet() + "-" + to.replaceAll("[^A-Za-z0-9.@_-]", "_");
        try {
            Files.createDirectories(folder);
            String text = "From: " + FROM + "\n"
                    + "To: " + to + "\n"
                    + "Date: " + now + "\n"
                    + "Subject: " + subject + "\n"
                    + (attachmentName == null ? "" : "Attachment: " + name + "-" + attachmentName + "\n")
                    + "\n" + body + "\n";
            Files.writeString(folder.resolve(name + ".txt"), text, StandardCharsets.UTF_8);
            if (attachmentName != null) {
                Files.writeString(folder.resolve(name + "-" + attachmentName), attachment, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.warn("Could not write the e-mail for {} to {}: {}", to, folder, e.getMessage());
        }
    }
}
