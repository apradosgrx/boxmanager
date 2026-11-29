package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.CoachPayRequest;
import com.boxmanager.dto.CoachPayResponse;
import com.boxmanager.dto.SessionPayRequest;
import com.boxmanager.dto.SessionPayResponse;
import com.boxmanager.service.CoachPayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/coach-pay")
@Tag(name = "Coach pay")
public class CoachPayController {

    private final CoachPayService coachPayService;

    public CoachPayController(CoachPayService coachPayService) {
        this.coachPayService = coachPayService;
    }

    @PostMapping("/report")
    @Operation(summary = "Pay for a coach over a date range (FINANCE); ineligible sessions listed with a reason")
    public CoachPayResponse report(@ActingUser Long actorId, @Valid @RequestBody CoachPayRequest r) {
        return CoachPayResponse.from(coachPayService.calculateForCoach(actorId, r.ruleType(), r.rate(),
                r.coachId(), r.from(), r.to()));
    }

    @PostMapping("/session")
    @Operation(summary = "Pay for one session (FINANCE); 422 if not COMPLETED with confirmed attendance")
    public SessionPayResponse session(@ActingUser Long actorId, @Valid @RequestBody SessionPayRequest r) {
        BigDecimal amount = coachPayService.calculateForSession(actorId, r.ruleType(), r.rate(), r.sessionId());
        return new SessionPayResponse(r.sessionId(), r.ruleType(), r.rate(), amount);
    }
}
