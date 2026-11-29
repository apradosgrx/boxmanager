package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * An amount the gym plans to spend in a period (for example, coach pay for a quarter).
 * A budget is a plan, not money received: it is unrelated to invoices and payments.
 */
@Entity
@Table(name = "budgets")
public class Budget {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private BigDecimal allocatedAmount;

    @Column(nullable = false)
    private LocalDate periodStart;

    @Column(nullable = false)
    private LocalDate periodEnd;

    protected Budget() {
        // required by JPA
    }

    public Budget(String name, BigDecimal allocatedAmount, LocalDate periodStart, LocalDate periodEnd) {
        this.name = Objects.requireNonNull(name, "name is required");
        Objects.requireNonNull(allocatedAmount, "allocatedAmount is required");
        if (allocatedAmount.signum() < 0) {
            throw new IllegalArgumentException("allocatedAmount must not be negative");
        }
        this.allocatedAmount = allocatedAmount;
        this.periodStart = Objects.requireNonNull(periodStart, "periodStart is required");
        this.periodEnd = Objects.requireNonNull(periodEnd, "periodEnd is required");
        if (periodEnd.isBefore(periodStart)) {
            throw new IllegalArgumentException("periodEnd must not be before periodStart");
        }
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getAllocatedAmount() {
        return allocatedAmount;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }
}
