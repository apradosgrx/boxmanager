package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.util.Objects;

/**
 * A coach teaches one class type (their specialty), takes attendance in those classes and records the
 * members' results. Role: {@link Role#HYROX_COACH} or {@link Role#STRENGTH_COACH}, from the specialty.
 */
@Entity
@DiscriminatorValue("COACH")
public class Coach extends Person {

    /** (Nullable only because of the shared table; the constructor always sets it.) */
    @Enumerated(EnumType.STRING)
    @Column
    private Specialty specialty;

    protected Coach() {
        // required by JPA
    }

    public Coach(String firstName, String lastName, String email, String phone, Specialty specialty) {
        super(firstName, lastName, email, phone);
        this.specialty = Objects.requireNonNull(specialty, "specialty is required");
    }

    public Specialty getSpecialty() {
        return specialty;
    }

    /** A coach may only teach classes of their own specialty. */
    public boolean canTeach(Specialty type) {
        return specialty == type;
    }

    @Override
    public Role getRole() {
        return specialty == Specialty.HYROX ? Role.HYROX_COACH : Role.STRENGTH_COACH;
    }

    @Override
    public String getRoleDescription() {
        return specialty + " coach: takes attendance in " + specialty + " classes and records results.";
    }

    /** A coach manages (takes attendance in) the classes of their own specialty only. */
    @Override
    public boolean canManage(ClassSession session) {
        return session != null && canTeach(session.getType());
    }

    /** e.g. "Ana Ruiz <ana.ruiz@boxmanager.test> (HYROX coach)". */
    @Override
    public String toString() {
        return super.toString() + " (" + specialty + " coach)";
    }
}
