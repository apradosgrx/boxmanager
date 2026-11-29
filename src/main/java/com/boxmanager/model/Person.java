package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

import java.util.Objects;

/**
 * Shared identity data for members and coaches. It is a {@link MappedSuperclass},
 * so its fields become columns of each concrete subclass table and it is not a table itself.
 */
@MappedSuperclass
public abstract class Person {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false)
    private String email;

    private String phone;

    protected Person() {
        // required by JPA
    }

    protected Person(String firstName, String lastName, String email, String phone) {
        this.firstName = Objects.requireNonNull(firstName, "firstName is required");
        this.lastName = Objects.requireNonNull(lastName, "lastName is required");
        this.email = Objects.requireNonNull(email, "email is required");
        this.phone = phone;
    }

    public Long getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    /** e.g. "Laura Gomez <laura.gomez@example.com>". Subclasses add their own details with super.toString(). */
    @Override
    public String toString() {
        return getFullName() + " <" + email + ">";
    }
}
