package com.boxmanager.service;

import com.boxmanager.model.Coach;
import com.boxmanager.model.PayRuleType;

import java.math.BigDecimal;
import java.util.List;

/** Coach pay for a date range: every session with its eligibility, and the total of the eligible ones. */
public record CoachPayReport(Coach coach, PayRuleType ruleType, BigDecimal rate,
                             List<CoachPayLine> lines, BigDecimal total) {
}
