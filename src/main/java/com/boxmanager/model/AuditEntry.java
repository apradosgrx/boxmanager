package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.Objects;

/** One change to a price, payment, invoice or pay rule, with old and new values. */
@Entity
@Table(name = "audit_entries")
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String userName;

    @Column(nullable = false)
    private String action;

    @Column(nullable = false)
    private String entity;

    @Column(length = 2000)
    private String oldValue;

    @Column(length = 2000)
    private String newValue;

    @Column(nullable = false)
    private LocalDateTime timestamp;

    protected AuditEntry() {
        // required by JPA
    }

    public AuditEntry(String userName, String action, String entity,
                      String oldValue, String newValue, LocalDateTime timestamp) {
        this.userName = Objects.requireNonNull(userName, "userName is required");
        this.action = Objects.requireNonNull(action, "action is required");
        this.entity = Objects.requireNonNull(entity, "entity is required");
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp is required");
    }

    public Long getId() {
        return id;
    }

    public String getUserName() {
        return userName;
    }

    public String getAction() {
        return action;
    }

    public String getEntity() {
        return entity;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }
}
