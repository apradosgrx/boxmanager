package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.Objects;

/** A member's place in a class: confirmed, waitlisted, or already finished (attended/no-show/cancelled). */
@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private Member member;

    @ManyToOne(optional = false)
    private ClassSession session;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    @Column(nullable = false)
    private LocalDateTime bookedAt;

    private Integer waitlistPosition;

    protected Booking() {
        // required by JPA
    }

    private Booking(Member member, ClassSession session, BookingStatus status,
                    LocalDateTime bookedAt, Integer waitlistPosition) {
        this.member = Objects.requireNonNull(member, "member is required");
        this.session = Objects.requireNonNull(session, "session is required");
        this.status = status;
        this.bookedAt = Objects.requireNonNull(bookedAt, "bookedAt is required");
        this.waitlistPosition = waitlistPosition;
    }

    public static Booking confirmed(Member member, ClassSession session, LocalDateTime now) {
        return new Booking(member, session, BookingStatus.BOOKED, now, null);
    }

    public static Booking waitlisted(Member member, ClassSession session, int position, LocalDateTime now) {
        if (position < 1) {
            throw new IllegalArgumentException("waitlist position must be >= 1");
        }
        return new Booking(member, session, BookingStatus.WAITLISTED, now, position);
    }

    public void promoteFromWaitlist() {
        requireStatus(BookingStatus.WAITLISTED);
        this.status = BookingStatus.BOOKED;
        this.waitlistPosition = null;
    }

    /** Moves a waitlisted booking to a new place in the queue (used after someone leaves the waitlist). */
    public void moveToWaitlistPosition(int position) {
        requireStatus(BookingStatus.WAITLISTED);
        if (position < 1) {
            throw new IllegalArgumentException("waitlist position must be >= 1");
        }
        this.waitlistPosition = position;
    }

    public void markAttended() {
        requireStatus(BookingStatus.BOOKED);
        this.status = BookingStatus.ATTENDED;
    }

    public void markNoShow() {
        requireStatus(BookingStatus.BOOKED);
        this.status = BookingStatus.NO_SHOW;
    }

    public void cancel() {
        if (status != BookingStatus.BOOKED && status != BookingStatus.WAITLISTED) {
            throw new IllegalStateException("only BOOKED or WAITLISTED bookings can be cancelled");
        }
        this.status = BookingStatus.CANCELLED;
        this.waitlistPosition = null;
    }

    private void requireStatus(BookingStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("expected booking status " + expected + " but was " + status);
        }
    }

    public Long getId() {
        return id;
    }

    public Member getMember() {
        return member;
    }

    public ClassSession getSession() {
        return session;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public LocalDateTime getBookedAt() {
        return bookedAt;
    }

    public Integer getWaitlistPosition() {
        return waitlistPosition;
    }

    /** e.g. "Booking 7: MEM-0003 in session 12, WAITLISTED #1". */
    @Override
    public String toString() {
        return "Booking " + id + ": " + member.getMemberCode() + " in session " + session.getId() + ", " + status
                + (waitlistPosition != null ? " #" + waitlistPosition : "");
    }
}
