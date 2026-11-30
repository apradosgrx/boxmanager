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

/**
 * A one-time link to choose a new password ("I forgot my password"). The link holds a long random token; it
 * works once and only until {@code expiresAt}.
 */
@Entity
@Table(name = "password_reset_tokens")
public class PasswordResetToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String token;

    @ManyToOne(optional = false)
    private Person person;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false)
    private boolean used;

    protected PasswordResetToken() {
        // required by JPA
    }

    public PasswordResetToken(String token, Person person, LocalDateTime expiresAt) {
        this.token = Objects.requireNonNull(token, "token is required");
        this.person = Objects.requireNonNull(person, "person is required");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt is required");
    }

    /** True when the link was not used yet and has not expired at {@code now}. */
    public boolean isUsableAt(LocalDateTime now) {
        return !used && now.isBefore(expiresAt);
    }

    public void markUsed() {
        this.used = true;
    }

    public Long getId() {
        return id;
    }

    public String getToken() {
        return token;
    }

    public Person getPerson() {
        return person;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public boolean isUsed() {
        return used;
    }

    /** Never shows the token: it is a secret. */
    @Override
    public String toString() {
        return "PasswordResetToken for " + person.getFullName() + (used ? " (used)" : " (expires " + expiresAt + ")");
    }
}
