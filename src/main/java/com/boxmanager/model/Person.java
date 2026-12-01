package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;

import java.util.Objects;

/**
 * Everybody who appears in BoxManager: clients ({@link Member}), {@link Coach}es, {@link Receptionist}s,
 * {@link FinanceOfficer}s and {@link Admin}s. The data they all share (name, contact details and the
 * login) lives here once, so the subclasses do not repeat it.
 *
 * <p>All subclasses share one table (SINGLE_TABLE); the {@code person_type} column says which subclass a
 * row is. The role of a person is decided by its class: each subclass implements {@link #getRole()}.
 *
 * <p>The {@code can...} methods are the permissions that depend on the role. Here they all answer "no";
 * each subclass overrides only the ones its role is allowed to do. The services call them, so Java's
 * dynamic binding picks the right answer for the real type of the logged-in person.
 */
@Entity
@Table(name = "people")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "person_type", discriminatorType = DiscriminatorType.STRING)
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

    /** Login name. Null for a member registered at the front desk without an online account. */
    @Column(unique = true)
    private String username;

    /** BCrypt hash of the password, never the password itself. */
    @Column(length = 100)
    private String passwordHash;

    protected Person() {
        // required by JPA
    }

    protected Person(String firstName, String lastName, String email, String phone) {
        this.firstName = Objects.requireNonNull(firstName, "firstName is required");
        this.lastName = Objects.requireNonNull(lastName, "lastName is required");
        this.email = Objects.requireNonNull(email, "email is required");
        this.phone = phone;
    }

    /** The role this kind of person has. Each subclass answers with its own role. */
    public abstract Role getRole();

    /** One sentence about what this role does in the gym, shown on the user's pages. */
    public abstract String getRoleDescription();

    /** May this person book (or cancel) classes for {@code member}? Receptionists and the member themself. */
    public boolean canBookFor(Member member) {
        return false;
    }

    /** May this person take attendance in {@code session}? Only the coach of that class type. */
    public boolean canManage(ClassSession session) {
        return false;
    }

    /** May this person see and change invoices, payments and coach pay? Only finance. */
    public boolean canManageBilling() {
        return false;
    }

    /** May this person edit other people's details? Only the admin. */
    public boolean canEditUsers() {
        return false;
    }

    /** May this person delete {@code target}? Only the admin, and never an administrator account. */
    public boolean canDelete(Person target) {
        return false;
    }

    /**
     * May this person see lists and searches over all the clients? Everybody except a client. Unlike the
     * other {@code can...} methods this one answers "yes" here, because only {@link Member} has to say "no".
     */
    public boolean canSeeAllClients() {
        return true;
    }

    /** May this person see the personal data of {@code member} (bookings, results, details)? Same idea as above. */
    public boolean canViewMember(Member member) {
        return true;
    }

    /** Gives the person a login (username + BCrypt hash). */
    public void assignLogin(String username, String passwordHash) {
        this.username = Objects.requireNonNull(username, "username is required");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash is required");
    }

    public boolean hasLogin() {
        return username != null && passwordHash != null;
    }

    /** Changes the name and contact details (used by the admin's Users page). */
    public void updateDetails(String firstName, String lastName, String email, String phone) {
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

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    /** Name written in the audit log: the username, or the full name for someone without a login. */
    public String getAuditName() {
        return username != null ? username : getFullName();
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
