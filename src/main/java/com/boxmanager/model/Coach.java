package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.Objects;

@Entity
@Table(name = "coaches")
public class Coach extends Person {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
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

    /** e.g. "Ana Ruiz <ana.ruiz@boxmanager.test> (HYROX coach)". */
    @Override
    public String toString() {
        return super.toString() + " (" + specialty + " coach)";
    }
}
