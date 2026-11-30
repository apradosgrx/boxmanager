package com.boxmanager.service;

import com.boxmanager.exception.CoachNotFoundException;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.SessionConflictException;
import com.boxmanager.exception.SessionNotFoundException;
import com.boxmanager.model.Booking;
import com.boxmanager.model.BookingStatus;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.repository.BookingRepository;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Business rule 1: the schedule. No double-booked coach or room, and coaches teach only their specialty. */
@Service
@Transactional
public class ScheduleService {

    private final ClassSessionRepository sessions;
    private final CoachRepository coaches;
    private final BookingRepository bookings;
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;

    public ScheduleService(ClassSessionRepository sessions, CoachRepository coaches, BookingRepository bookings,
                           NotificationSender notifier, AccessControl access, Clock clock) {
        this.sessions = sessions;
        this.coaches = coaches;
        this.bookings = bookings;
        this.notifier = notifier;
        this.access = access;
        this.clock = clock;
    }

    public ClassSession createSession(Long actorId, Specialty type, Long coachId, String room,
                                      LocalDateTime start, int durationMinutes, int capacity) {
        access.require(actorId, Role.RECEPTIONIST);
        ClassSession candidate = buildCandidate(type, coachId, room, start, durationMinutes, capacity);
        Optional<String> conflict = findConflict(candidate);
        if (conflict.isPresent()) {
            throw new SessionConflictException(conflict.get());
        }
        return sessions.save(candidate);
    }

    /**
     * For the schedule generator, which acts for the system (no actor) and expects some slots to be busy.
     * Same rules as {@link #createSession}, but a busy coach or room gives an empty result instead of an
     * exception: an exception inside a transaction would mark the whole transaction as rollback-only.
     */
    public Optional<ClassSession> createGenerated(Specialty type, Long coachId, String room, LocalDateTime start,
                                                  int durationMinutes, int capacity) {
        ClassSession candidate = buildCandidate(type, coachId, room, start, durationMinutes, capacity);
        if (findConflict(candidate).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(sessions.save(candidate));
    }

    private ClassSession buildCandidate(Specialty type, Long coachId, String room, LocalDateTime start,
                                        int durationMinutes, int capacity) {
        Coach coach = coaches.findById(coachId)
                .orElseThrow(() -> new CoachNotFoundException("Coach not found: " + coachId));
        if (!coach.canTeach(type)) {
            throw new SessionConflictException(coach.getFullName() + " is a " + coach.getSpecialty()
                    + " coach and cannot teach a " + type + " class");
        }
        try {
            return new ClassSession(type, coach, room, start, durationMinutes, capacity);
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    /** Why the coach or the room is not free for this class, or empty when both are free (business rule 1). */
    private Optional<String> findConflict(ClassSession candidate) {
        List<ClassSession> nearby = sessions.findConflictCandidates(candidate.getCoach(), candidate.getRoom(),
                SessionStatus.SCHEDULED, candidate.getStart().minusDays(1), candidate.getStart().plusDays(1));
        return nearby.stream().filter(existing -> existing.overlapsWith(candidate))
                .map(existing -> conflictMessage(existing, candidate)).findFirst();
    }

    private static String conflictMessage(ClassSession existing, ClassSession candidate) {
        if (existing.getRoom().equalsIgnoreCase(candidate.getRoom())) {
            return "Room " + candidate.getRoom() + " is already in use from " + existing.getStart()
                    + " to " + existing.getEnd();
        }
        return candidate.getCoach().getFullName() + " is already teaching from " + existing.getStart()
                + " to " + existing.getEnd();
    }

    /** Cancels the class. Booked members get their credit back and a notification. */
    public ClassSession cancelSession(Long actorId, Long sessionId) {
        access.require(actorId, Role.RECEPTIONIST);
        ClassSession session = findSession(sessionId);
        try {
            session.cancel();
        } catch (IllegalStateException e) {
            throw new SessionConflictException("Only scheduled sessions can be cancelled");
        }
        for (Booking booking : bookings.findBySession(session)) {
            if (booking.getStatus() == BookingStatus.BOOKED) {
                booking.cancel();
                Membership membership = booking.getMember().getMembership();
                if (membership != null) {
                    membership.refundCredit();
                }
                notifier.send(booking.getMember(), NotificationSender.CHANNEL_SESSION_CANCELLED,
                        "Your " + session.getType() + " class on " + session.getStart() + " was cancelled");
            } else if (booking.getStatus() == BookingStatus.WAITLISTED) {
                booking.cancel();
            }
        }
        return session;
    }

    @Transactional(readOnly = true)
    public List<ClassSession> sessionsBetween(Long actorId, LocalDate fromDate, LocalDate toDateInclusive) {
        access.requireActor(actorId);
        return sessions.findByStartBetweenOrderByStartAsc(
                fromDate.atStartOfDay(), toDateInclusive.plusDays(1).atStartOfDay());
    }

    /** Sessions from Monday to Sunday of the week containing {@code day} (today when null). */
    @Transactional(readOnly = true)
    public List<ClassSession> sessionsInWeekOf(Long actorId, LocalDate day) {
        LocalDate monday = (day == null ? LocalDate.now(clock) : day).with(DayOfWeek.MONDAY);
        return sessionsBetween(actorId, monday, monday.plusDays(6));
    }

    @Transactional(readOnly = true)
    public ClassSession get(Long actorId, Long sessionId) {
        access.requireActor(actorId);
        return findSession(sessionId);
    }

    @Transactional(readOnly = true)
    public List<Coach> listCoaches(Long actorId) {
        access.requireStaff(actorId);
        return coaches.findAll();
    }

    ClassSession findSession(Long sessionId) {
        return sessions.findById(sessionId)
                .orElseThrow(() -> new SessionNotFoundException("Session not found: " + sessionId));
    }
}
