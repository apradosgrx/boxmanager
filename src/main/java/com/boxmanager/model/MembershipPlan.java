package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Base class for the plans a gym sells. All plans share one table (SINGLE_TABLE)
 * and the subclass is stored in the plan_type column.
 */
@Entity
@Table(name = "membership_plans")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "plan_type", discriminatorType = DiscriminatorType.STRING)
public abstract class MembershipPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private BigDecimal monthlyPrice;

    protected MembershipPlan() {
        // required by JPA
    }

    protected MembershipPlan(String name, BigDecimal monthlyPrice) {
        this.name = Objects.requireNonNull(name, "name is required");
        this.monthlyPrice = requirePositive(monthlyPrice, "monthlyPrice");
    }

    static BigDecimal requirePositive(BigDecimal value, String field) {
        Objects.requireNonNull(value, field + " is required");
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(field + " must be positive");
        }
        return value;
    }

    /**
     * Prorated charge for a partial month: monthlyPrice × daysLeft / daysInMonth,
     * rounded HALF_UP to 2 decimals. Example: 90 EUR, 15 of 30 days → 45.00.
     */
    public BigDecimal proratedPrice(int daysLeft, int daysInMonth) {
        if (daysInMonth <= 0) {
            throw new IllegalArgumentException("daysInMonth must be positive");
        }
        if (daysLeft < 0 || daysLeft > daysInMonth) {
            throw new IllegalArgumentException("daysLeft must be between 0 and " + daysInMonth);
        }
        return monthlyPrice
                .multiply(BigDecimal.valueOf(daysLeft))
                .divide(BigDecimal.valueOf(daysInMonth), 2, RoundingMode.HALF_UP);
    }

    /** Whether a member who has already used {@code classesUsed} classes may book another. */
    public abstract boolean hasQuotaLeft(int classesUsed);

    /** Does a membership on this plan renew every month? A single-class plan does not. */
    public boolean isRecurring() {
        return true;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getMonthlyPrice() {
        return monthlyPrice;
    }

    /** e.g. "Unlimited (€90.00/month)". Each subclass adds what it includes, so the text depends on the real type. */
    @Override
    public String toString() {
        return name + " (€" + monthlyPrice.setScale(2, RoundingMode.HALF_UP).toPlainString() + "/month)";
    }
}
