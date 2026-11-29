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
import jakarta.persistence.Version;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * A scheduled class. {@code bookedCount} is kept on the session so the capacity check and
 * the increment happen on the same row. {@link #version} is the optimistic lock that
 * protects the last spot from two concurrent bookings.
 */
@Entity
@Table(name = "class_sessions")
public class ClassSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Specialty type;

    @ManyToOne(optional = false)
    private Coach coach;

    @Column(nullable = false)
    private String room;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime start;

    @Column(nullable = false)
    private int durationMinutes;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int bookedCount;

    @Column(nullable = false)
    private int attendedCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SessionStatus status = SessionStatus.SCHEDULED;

    @Column(nullable = false)
    private boolean attendanceConfirmed;

    @Version
    private Long version;

    protected ClassSession() {
        // required by JPA
    }

    public ClassSession(Specialty type, Coach coach, String room, LocalDateTime start,
                        int durationMinutes, int capacity) {
        this.type = Objects.requireNonNull(type, "type is required");
        this.coach = Objects.requireNonNull(coach, "coach is required");
        this.room = Objects.requireNonNull(room, "room is required");
        this.start = Objects.requireNonNull(start, "start is required");
        if (durationMinutes <= 0) {
            throw new IllegalArgumentException("durationMinutes must be positive");
        }
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.durationMinutes = durationMinutes;
        this.capacity = capacity;
    }

    public LocalDateTime getEnd() {
        return start.plusMinutes(durationMinutes);
    }

    /** True when the two time ranges share any minute. Touching end/start is not an overlap. */
    public boolean overlapsWith(ClassSession other) {
        Objects.requireNonNull(other, "other is required");
        return start.isBefore(other.getEnd()) && other.start.isBefore(getEnd());
    }

    public boolean isFull() {
        return bookedCount >= capacity;
    }

    public int getSpotsLeft() {
        return Math.max(0, capacity - bookedCount);
    }

    public void reserveSpot() {
        if (status != SessionStatus.SCHEDULED) {
            throw new IllegalStateException("session is not scheduled");
        }
        if (isFull()) {
            throw new IllegalStateException("session is full");
        }
        bookedCount++;
    }

    public void releaseSpot() {
        if (bookedCount == 0) {
            throw new IllegalStateException("no booked spots to release");
        }
        bookedCount--;
    }

    public void markCompleted() {
        requireStatus(SessionStatus.SCHEDULED);
        status = SessionStatus.COMPLETED;
    }

    public void cancel() {
        requireStatus(SessionStatus.SCHEDULED);
        status = SessionStatus.CANCELLED;
    }

    /** Records how many members actually attended. Only allowed after the class has completed. */
    public void confirmAttendance(int attended) {
        requireStatus(SessionStatus.COMPLETED);
        if (attended < 0 || attended > bookedCount) {
            throw new IllegalArgumentException("attended must be between 0 and " + bookedCount);
        }
        this.attendedCount = attended;
        this.attendanceConfirmed = true;
    }

    private void requireStatus(SessionStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("expected status " + expected + " but was " + status);
        }
    }

    public Long getId() {
        return id;
    }

    public Specialty getType() {
        return type;
    }

    public Coach getCoach() {
        return coach;
    }

    public String getRoom() {
        return room;
    }

    public LocalDateTime getStart() {
        return start;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getBookedCount() {
        return bookedCount;
    }

    public int getAttendedCount() {
        return attendedCount;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public boolean isAttendanceConfirmed() {
        return attendanceConfirmed;
    }

    public Long getVersion() {
        return version;
    }

    /** e.g. "HYROX session 12 on 2026-11-30T07:00 in Room A with Ana Ruiz (2/2 booked, SCHEDULED)". */
    @Override
    public String toString() {
        return type + " session " + id + " on " + start + " in " + room + " with " + coach.getFullName()
                + " (" + bookedCount + "/" + capacity + " booked, " + status + ")";
    }
}
