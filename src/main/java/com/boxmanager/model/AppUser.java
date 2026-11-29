package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.Objects;

/**
 * A staff user. The acting user is identified by the X-User-Id header, which holds this id.
 * The password is stored only as a BCrypt hash, never in plain text.
 */
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(nullable = false, length = 100)
    private String passwordHash;

    protected AppUser() {
        // required by JPA
    }

    public AppUser(String username, String displayName, Role role, String passwordHash) {
        this.username = Objects.requireNonNull(username, "username is required");
        this.displayName = Objects.requireNonNull(displayName, "displayName is required");
        this.role = Objects.requireNonNull(role, "role is required");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash is required");
    }

    /** Gives the user another role (SYS_ADMIN only; checked by UserService). */
    public void changeRole(Role newRole) {
        this.role = Objects.requireNonNull(newRole, "role is required");
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Role getRole() {
        return role;
    }

    /** e.g. "reception (RECEPTIONIST)". Never includes the password hash. */
    @Override
    public String toString() {
        return username + " (" + role + ")";
    }

    /** Two AppUser objects are the same user when they have the same username (unique, set in the constructor). */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AppUser)) {
            return false;
        }
        AppUser that = (AppUser) other;
        return username.equals(that.getUsername());
    }

    @Override
    public int hashCode() {
        return username.hashCode();
    }
}
