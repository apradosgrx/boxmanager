package com.boxmanager.dto;

import com.boxmanager.model.PayRuleType;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Coach pay for a date range. {@code rate} is only checked for presence here: a zero or negative
 * rate is rejected by the pay rule itself with InvalidPaymentRuleException (business rule).
 */
public record CoachPayRequest(
        @NotNull PayRuleType ruleType,
        @NotNull BigDecimal rate,
        @NotNull Long coachId,
        @NotNull LocalDate from,
        @NotNull LocalDate to) {
}
