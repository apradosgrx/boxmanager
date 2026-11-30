package com.boxmanager.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A bill sent to a member. Its outstanding amount is the amount minus all payments. */
@Entity
@Table(name = "invoices")
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String code;

    @ManyToOne(optional = false)
    private Member member;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDate issueDate;

    @Column(nullable = false)
    private LocalDate dueDate;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("paymentDate ASC")
    private List<Payment> payments = new ArrayList<>();

    protected Invoice() {
        // required by JPA
    }

    public Invoice(String code, Member member, BigDecimal amount, LocalDate issueDate, LocalDate dueDate) {
        this.code = Objects.requireNonNull(code, "code is required");
        this.member = Objects.requireNonNull(member, "member is required");
        Objects.requireNonNull(amount, "amount is required");
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        this.amount = amount;
        this.issueDate = Objects.requireNonNull(issueDate, "issueDate is required");
        this.dueDate = Objects.requireNonNull(dueDate, "dueDate is required");
        if (dueDate.isBefore(issueDate)) {
            throw new IllegalArgumentException("dueDate must not be before issueDate");
        }
    }

    public BigDecimal getPaidTotal() {
        return payments.stream()
                .map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal outstanding() {
        return amount.subtract(getPaidTotal()).max(BigDecimal.ZERO);
    }

    /** True when at least one of {@code invoices} is overdue on {@code today}. */
    public static boolean anyOverdue(List<Invoice> invoices, LocalDate today) {
        for (Invoice invoice : invoices) {
            if (invoice.isOverdue(today)) {
                return true;
            }
        }
        return false;
    }

    public boolean isOverdue(LocalDate today) {
        Objects.requireNonNull(today, "today is required");
        return outstanding().signum() > 0 && today.isAfter(dueDate);
    }

    /** Records a payment. It cannot be more than the outstanding amount. */
    public Payment recordPayment(BigDecimal paymentAmount, LocalDate date) {
        Objects.requireNonNull(paymentAmount, "paymentAmount is required");
        Objects.requireNonNull(date, "date is required");
        if (paymentAmount.signum() <= 0) {
            throw new IllegalArgumentException("payment amount must be positive");
        }
        if (paymentAmount.compareTo(outstanding()) > 0) {
            throw new IllegalArgumentException("payment exceeds outstanding amount " + outstanding());
        }
        Payment payment = new Payment(this, paymentAmount, date);
        payments.add(payment);
        return payment;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public Member getMember() {
        return member;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public List<Payment> getPayments() {
        return Collections.unmodifiableList(payments);
    }

    /** e.g. "INV-00002 for MEM-0002: €70.00, outstanding €30.00, due 2026-12-10". */
    @Override
    public String toString() {
        return code + " for " + member.getMemberCode() + ": €" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString()
                + ", outstanding €" + outstanding().setScale(2, RoundingMode.HALF_UP).toPlainString() + ", due " + dueDate;
    }

    /** Two Invoice objects are the same invoice when they have the same code (unique, set in the constructor). */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Invoice)) {
            return false;
        }
        Invoice that = (Invoice) other;
        return code.equals(that.getCode());
    }

    @Override
    public int hashCode() {
        return code.hashCode();
    }
}
