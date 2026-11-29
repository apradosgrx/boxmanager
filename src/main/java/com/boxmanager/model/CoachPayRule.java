package com.boxmanager.model;

import java.math.BigDecimal;

/**
 * Strategy for calculating a coach's pay for one class.
 * Implementations: {@link PerClassRule} and {@link PerAttendeeRule}.
 */
public interface CoachPayRule {

    /** Pay for the given session. The service checks eligibility before calling this. */
    BigDecimal calculate(ClassSession session);
}
