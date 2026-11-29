package com.boxmanager.service;

import com.boxmanager.exception.CoachNotFoundException;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.SessionNotEligibleException;
import com.boxmanager.exception.SessionNotFoundException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Coach;
import com.boxmanager.model.CoachPayRule;
import com.boxmanager.model.PayRuleType;
import com.boxmanager.model.Role;
import com.boxmanager.model.SessionStatus;
import com.boxmanager.repository.ClassSessionRepository;
import com.boxmanager.repository.CoachRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Business rule 6: coach pay. Only COMPLETED sessions with confirmed attendance are paid.
 * The pay rule (Strategy pattern) is chosen by FINANCE and every use is audited.
 */
@Service
@Transactional
public class CoachPayService {

    private final ClassSessionRepository sessions;
    private final CoachRepository coaches;
    private final AuditService audit;
    private final AccessControl access;

    public CoachPayService(ClassSessionRepository sessions, CoachRepository coaches,
                           AuditService audit, AccessControl access) {
        this.sessions = sessions;
        this.coaches = coaches;
        this.audit = audit;
        this.access = access;
    }

    /** Pay for one session. Throws SessionNotEligibleException if it is not completed and confirmed. */
    public BigDecimal calculateForSession(Long actorId, PayRuleType ruleType, BigDecimal rate, Long sessionId) {
        AppUser actor = access.require(actorId, Role.FINANCE);
        CoachPayRule rule = ruleType.toRule(rate);
        ClassSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new SessionNotFoundException("Session not found: " + sessionId));
        Optional<String> reason = ineligibility(session);
        if (reason.isPresent()) {
            throw new SessionNotEligibleException("Session " + sessionId + " is not eligible for pay: " + reason.get());
        }
        auditRule(actor, ruleType, rate, "session " + sessionId);
        return rule.calculate(session);
    }

    /** Pay for all of a coach's sessions in [from, to]. Ineligible sessions are listed with a reason. */
    public CoachPayReport calculateForCoach(Long actorId, PayRuleType ruleType, BigDecimal rate,
                                            Long coachId, LocalDate from, LocalDate to) {
        AppUser actor = access.require(actorId, Role.FINANCE);
        if (from.isAfter(to)) {
            throw new InvalidRequestException("'from' must not be after 'to'");
        }
        CoachPayRule rule = ruleType.toRule(rate);
        Coach coach = coaches.findById(coachId)
                .orElseThrow(() -> new CoachNotFoundException("Coach not found: " + coachId));

        List<CoachPayLine> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (ClassSession session : sessions.findByCoachAndStartBetweenOrderByStartAsc(
                coach, from.atStartOfDay(), to.plusDays(1).atStartOfDay())) {
            Optional<String> reason = ineligibility(session);
            if (reason.isPresent()) {
                lines.add(new CoachPayLine(session, false, reason.get(), BigDecimal.ZERO.setScale(2)));
            } else {
                BigDecimal amount = rule.calculate(session);
                total = total.add(amount);
                lines.add(new CoachPayLine(session, true, "", amount));
            }
        }
        auditRule(actor, ruleType, rate, coach.getFullName() + " " + from + ".." + to);
        return new CoachPayReport(coach, ruleType, rate, lines, total);
    }

    /** Why a session cannot be paid, or empty when it can. */
    static Optional<String> ineligibility(ClassSession session) {
        if (session.getStatus() == SessionStatus.CANCELLED) {
            return Optional.of("Session was cancelled");
        }
        if (session.getStatus() != SessionStatus.COMPLETED) {
            return Optional.of("Session is not completed yet");
        }
        if (!session.isAttendanceConfirmed()) {
            return Optional.of("Attendance is not confirmed");
        }
        return Optional.empty();
    }

    private void auditRule(AppUser actor, PayRuleType ruleType, BigDecimal rate, String scope) {
        audit.record(actor.getUsername(), "PAY_RULE_APPLIED", "CoachPayRule", null,
                ruleType + " " + rate + " EUR for " + scope);
    }
}
