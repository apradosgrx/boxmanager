package com.boxmanager.dto;

import com.boxmanager.model.ClassSession;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;

import java.time.LocalDateTime;

public record SessionResponse(Long id, Specialty type, Long coachId, String coachName, String room,
                              LocalDateTime start, LocalDateTime end, int durationMinutes, int capacity,
                              int bookedCount, int spotsLeft, SessionStatus status,
                              boolean attendanceConfirmed, int attendedCount) {

    public static SessionResponse from(ClassSession s) {
        return new SessionResponse(s.getId(), s.getType(), s.getCoach().getId(), s.getCoach().getFullName(),
                s.getRoom(), s.getStart(), s.getEnd(), s.getDurationMinutes(), s.getCapacity(),
                s.getBookedCount(), s.getSpotsLeft(), s.getStatus(), s.isAttendanceConfirmed(),
                s.getAttendedCount());
    }
}
