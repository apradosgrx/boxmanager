package com.boxmanager.model;

import com.boxmanager.exception.InvalidPaymentRuleException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Pays a flat fee per class, no matter how many members attended. */
public record PerClassRule(BigDecimal feePerClass) implements CoachPayRule {

    public PerClassRule {
        if (feePerClass == null || feePerClass.signum() <= 0) {
            throw new InvalidPaymentRuleException("feePerClass must be a positive amount");
        }
    }

    @Override
    public BigDecimal calculate(ClassSession session) {
        return feePerClass.setScale(2, RoundingMode.HALF_UP);
    }
}
