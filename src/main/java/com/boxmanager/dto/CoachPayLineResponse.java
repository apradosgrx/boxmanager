package com.boxmanager.dto;

import com.boxmanager.model.SessionStatus;
import com.boxmanager.model.Specialty;
import com.boxmanager.service.CoachPayLine;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CoachPayLineResponse(Long sessionId, LocalDateTime start, Specialty type, SessionStatus status,
                                   int attendedCount, boolean eligible, String reason, BigDecimal amount) {

    public static CoachPayLineResponse from(CoachPayLine line) {
        return new CoachPayLineResponse(line.session().getId(), line.session().getStart(), line.session().getType(),
                line.session().getStatus(), line.session().getAttendedCount(), line.eligible(), line.reason(),
                line.amount());
    }
}
