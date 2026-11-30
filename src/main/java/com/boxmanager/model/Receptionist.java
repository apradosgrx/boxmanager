package com.boxmanager.model;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Front desk: registers members, sells plans, plans the schedule and books classes for any member.
 * Role: {@link Role#RECEPTIONIST}.
 */
@Entity
@DiscriminatorValue("RECEPTIONIST")
public class Receptionist extends Person {

    protected Receptionist() {
        // required by JPA
    }

    public Receptionist(String firstName, String lastName, String email, String phone) {
        super(firstName, lastName, email, phone);
    }

    @Override
    public Role getRole() {
        return Role.RECEPTIONIST;
    }

    @Override
    public String getRoleDescription() {
        return "Receptionist: registers members, sells plans, plans the schedule and books classes.";
    }

    /** The front desk may book and cancel for any member. */
    @Override
    public boolean canBookFor(Member member) {
        return member != null;
    }

    /** e.g. "Rita Reyes <rita@boxmanager.test> (receptionist)". */
    @Override
    public String toString() {
        return super.toString() + " (receptionist)";
    }
}
