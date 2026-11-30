package com.boxmanager.model;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * System administrator: manages the user accounts (edits details, deletes clients) and reviews the audit
 * log and the notifications. Role: {@link Role#SYS_ADMIN}.
 */
@Entity
@DiscriminatorValue("ADMIN")
public class Admin extends Person {

    protected Admin() {
        // required by JPA
    }

    public Admin(String firstName, String lastName, String email, String phone) {
        super(firstName, lastName, email, phone);
    }

    @Override
    public Role getRole() {
        return Role.SYS_ADMIN;
    }

    @Override
    public String getRoleDescription() {
        return "Administrator: manages user accounts, deletes clients and reviews the audit log.";
    }

    @Override
    public boolean canEditUsers() {
        return true;
    }

    /** An admin may delete clients ({@link Member}s) only; staff accounts are never deleted. */
    @Override
    public boolean canDelete(Person target) {
        return target instanceof Member;
    }

    /** e.g. "Sam Admin <sam@boxmanager.test> (admin)". */
    @Override
    public String toString() {
        return super.toString() + " (admin)";
    }
}
