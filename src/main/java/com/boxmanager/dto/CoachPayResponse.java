package com.boxmanager.dto;

import com.boxmanager.model.PayRuleType;
import com.boxmanager.service.CoachPayReport;

import java.math.BigDecimal;
import java.util.List;

public record CoachPayResponse(Long coachId, String coachName, PayRuleType ruleType, BigDecimal rate,
                               List<CoachPayLineResponse> lines, BigDecimal total) {

    public static CoachPayResponse from(CoachPayReport report) {
        return new CoachPayResponse(report.coach().getId(), report.coach().getFullName(), report.ruleType(),
                report.rate(), report.lines().stream().map(CoachPayLineResponse::from).toList(), report.total());
    }
}
