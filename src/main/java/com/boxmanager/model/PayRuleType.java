package com.boxmanager.model;

import java.math.BigDecimal;

/** The kinds of coach pay rule. Each one builds its {@link CoachPayRule} strategy from a rate. */
public enum PayRuleType {
    PER_CLASS {
        @Override
        public CoachPayRule toRule(BigDecimal rate) {
            return new PerClassRule(rate);
        }
    },
    PER_ATTENDEE {
        @Override
        public CoachPayRule toRule(BigDecimal rate) {
            return new PerAttendeeRule(rate);
        }
    };

    /** Builds the rule. Throws InvalidPaymentRuleException when the rate is not positive. */
    public abstract CoachPayRule toRule(BigDecimal rate);
}
