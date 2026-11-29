package com.boxmanager.model;

import com.boxmanager.exception.InvalidPaymentRuleException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Pays a fee for each member who attended. Example: €3 × 12 attendees = €36.00. */
public record PerAttendeeRule(BigDecimal feePerAttendee) implements CoachPayRule {

    public PerAttendeeRule {
        if (feePerAttendee == null || feePerAttendee.signum() <= 0) {
            throw new InvalidPaymentRuleException("feePerAttendee must be a positive amount");
        }
    }

    @Override
    public BigDecimal calculate(ClassSession session) {
        return feePerAttendee
                .multiply(BigDecimal.valueOf(session.getAttendedCount()))
                .setScale(2, RoundingMode.HALF_UP);
    }
}
