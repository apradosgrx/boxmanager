package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** A member's current subscription to a plan. */
@Entity
@Table(name = "memberships")
public class Membership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private MembershipPlan plan;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    @Column(nullable = false)
    private int classesUsed;

    @Column(nullable = false)
    private boolean frozen;

    /** Null means "the plan decides": monthly plans renew, a single class does not. */
    @Column
    private Boolean autoRenew;

    /** When the client (or the front desk) cancelled; the plan then runs to its end date and does not renew. */
    @Column
    private LocalDateTime cancelledAt;

    @Column(length = 200)
    private String cancelReason;

    protected Membership() {
        // required by JPA
    }

    public Membership(MembershipPlan plan, LocalDate startDate, LocalDate endDate) {
        this.plan = Objects.requireNonNull(plan, "plan is required");
        this.startDate = Objects.requireNonNull(startDate, "startDate is required");
        this.endDate = Objects.requireNonNull(endDate, "endDate is required");
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must not be before startDate");
        }
    }

    /** True when the plan ended before {@code day}: the member must buy a new plan to book again. */
    public boolean isExpiredOn(LocalDate day) {
        return endDate.isBefore(day);
    }

    public boolean hasQuotaLeft() {
        return plan.hasQuotaLeft(classesUsed);
    }

    /**
     * Uses one class credit. The caller must check {@link #hasQuotaLeft()} first;
     * this method is a safety net for the model's own invariants.
     */
    public void consumeCredit() {
        if (frozen) {
            throw new IllegalStateException("membership is frozen");
        }
        if (!hasQuotaLeft()) {
            throw new IllegalStateException("no class credits left on plan " + plan.getName());
        }
        classesUsed++;
    }

    /**
     * Switches to {@code newPlan} and returns the prorated charge for the rest of the
     * current month, based on the days left until {@link #getEndDate()}.
     */
    public BigDecimal upgrade(MembershipPlan newPlan, LocalDate today) {
        BigDecimal charge = previewUpgradeCharge(newPlan, today);
        this.plan = newPlan;
        return charge;
    }

    /** The charge {@link #upgrade} would return, without changing anything. */
    public BigDecimal previewUpgradeCharge(MembershipPlan newPlan, LocalDate today) {
        Objects.requireNonNull(newPlan, "newPlan is required");
        Objects.requireNonNull(today, "today is required");
        int daysInMonth = today.lengthOfMonth();
        long rawDaysLeft = ChronoUnit.DAYS.between(today, endDate);
        int daysLeft = (int) Math.max(0, Math.min(rawDaysLeft, daysInMonth));
        return newPlan.proratedPrice(daysLeft, daysInMonth);
    }

    /** Gives back a credit, e.g. when a class is cancelled in time. Never goes below zero. */
    public void refundCredit() {
        if (classesUsed > 0) {
            classesUsed--;
        }
    }

    /** Does this membership renew by itself when it ends? */
    public boolean isAutoRenew() {
        return autoRenew != null ? autoRenew : plan.isRecurring();
    }

    public boolean isCancelled() {
        return cancelledAt != null;
    }

    /** The plan keeps working until its end date and then stops: it will not renew. */
    public void cancelAtPeriodEnd(LocalDateTime when, String reason) {
        this.autoRenew = false;
        this.cancelledAt = Objects.requireNonNull(when, "when is required");
        String text = reason == null ? "" : reason.strip();
        this.cancelReason = text.isEmpty() ? null : text.substring(0, Math.min(text.length(), 200));
    }

    /** Takes the cancellation back: the plan renews again. */
    public void resumeRenewal() {
        this.autoRenew = null;
        this.cancelledAt = null;
        this.cancelReason = null;
    }

    /** Starts a new month on the same plan: new dates and all the classes available again. */
    public void renewFrom(LocalDate start) {
        Objects.requireNonNull(start, "start is required");
        this.startDate = start;
        this.endDate = start.plusMonths(1).minusDays(1);
        this.classesUsed = 0;
    }

    /** Pauses the membership: no new bookings until it is unfrozen. Freezing twice changes nothing. */
    public void freeze() {
        this.frozen = true;
    }

    /** Re-activates a frozen membership so the member can book again. Unfreezing twice changes nothing. */
    public void unfreeze() {
        this.frozen = false;
    }

    public Long getId() {
        return id;
    }

    public MembershipPlan getPlan() {
        return plan;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public int getClassesUsed() {
        return classesUsed;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public boolean isFrozen() {
        return frozen;
    }

    /** e.g. "Unlimited (€90.00/month), unlimited classes, 2026-11-15 to 2026-12-14, 3 classes used". */
    @Override
    public String toString() {
        return plan + ", " + startDate + " to " + endDate + ", " + classesUsed + " classes used"
                + (frozen ? ", frozen" : "");
    }
}
