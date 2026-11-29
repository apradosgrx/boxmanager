package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.Objects;

/** A record that a notification was sent to a member. */
@Entity
@Table(name = "notification_logs")
public class NotificationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private Member recipient;

    @Column(nullable = false)
    private String channel;

    @Column(nullable = false, length = 1000)
    private String message;

    @Column(nullable = false)
    private LocalDateTime sentAt;

    protected NotificationLog() {
        // required by JPA
    }

    public NotificationLog(Member recipient, String channel, String message, LocalDateTime sentAt) {
        this.recipient = Objects.requireNonNull(recipient, "recipient is required");
        this.channel = Objects.requireNonNull(channel, "channel is required");
        this.message = Objects.requireNonNull(message, "message is required");
        this.sentAt = Objects.requireNonNull(sentAt, "sentAt is required");
    }

    public Long getId() {
        return id;
    }

    public Member getRecipient() {
        return recipient;
    }

    public String getChannel() {
        return channel;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }
}
