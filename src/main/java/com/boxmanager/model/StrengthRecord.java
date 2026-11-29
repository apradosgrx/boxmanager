package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/** A lift performed with a given weight and reps. */
@Entity
@Table(name = "strength_records")
public class StrengthRecord extends PerformanceRecord {

    private static final BigDecimal EPLEY_DIVISOR = BigDecimal.valueOf(30);

    @Column(nullable = false)
    private String lift;

    @Column(nullable = false)
    private BigDecimal weightKg;

    @Column(nullable = false)
    private int reps;

    protected StrengthRecord() {
        // required by JPA
    }

    public StrengthRecord(Member member, Coach coach, LocalDate recordDate,
                          String lift, BigDecimal weightKg, int reps) {
        super(member, coach, recordDate);
        this.lift = Objects.requireNonNull(lift, "lift is required");
        Objects.requireNonNull(weightKg, "weightKg is required");
        if (weightKg.signum() <= 0) {
            throw new IllegalArgumentException("weightKg must be positive");
        }
        if (reps < 1) {
            throw new IllegalArgumentException("reps must be at least 1");
        }
        this.weightKg = weightKg;
        this.reps = reps;
    }

    /** Epley formula: 1RM = weight × (1 + reps / 30), rounded HALF_UP to 2 decimals. */
    public BigDecimal estimateOneRepMax() {
        BigDecimal factor = BigDecimal.ONE.add(
                BigDecimal.valueOf(reps).divide(EPLEY_DIVISOR, 10, RoundingMode.HALF_UP));
        return weightKg.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public Specialty getSpecialty() {
        return Specialty.STRENGTH;
    }

    @Override
    public String summary() {
        return String.format("%s %s kg x %d", lift, weightKg.stripTrailingZeros().toPlainString(), reps);
    }

    public String getLift() {
        return lift;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public int getReps() {
        return reps;
    }
}
