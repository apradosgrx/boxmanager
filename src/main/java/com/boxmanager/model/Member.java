package com.boxmanager.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.Objects;

@Entity
@Table(name = "members")
public class Member extends Person {

    /** Business code such as MEM-0001. Assigned once, never changed. */
    @Column(nullable = false, unique = true, updatable = false)
    private String memberCode;

    @Column(nullable = false)
    private BigDecimal balance = BigDecimal.ZERO;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "membership_id")
    private Membership membership;

    protected Member() {
        // required by JPA
    }

    public Member(String firstName, String lastName, String email, String phone) {
        super(firstName, lastName, email, phone);
    }

    /** Formats a sequence number as a member code, e.g. 1 becomes MEM-0001. */
    public static String formatMemberCode(long sequenceNumber) {
        if (sequenceNumber < 1) {
            throw new IllegalArgumentException("sequenceNumber must be >= 1");
        }
        return String.format("MEM-%04d", sequenceNumber);
    }

    /** Assigns the member code once. The service passes in the next sequence number. */
    public void assignMemberCode(long sequenceNumber) {
        if (memberCode != null) {
            throw new IllegalStateException("memberCode already assigned: " + memberCode);
        }
        this.memberCode = formatMemberCode(sequenceNumber);
    }

    public String getMemberCode() {
        return memberCode;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void adjustBalance(BigDecimal delta) {
        this.balance = this.balance.add(delta);
    }

    public Membership getMembership() {
        return membership;
    }

    public void setMembership(Membership membership) {
        this.membership = membership;
    }

    /** e.g. "MEM-0001 Laura Gomez <laura.gomez@example.com>" (used in the notification log lines). */
    @Override
    public String toString() {
        return memberCode + " " + super.toString();
    }

    /**
     * Two Member objects are the same member when they have the same member code (it is unique and never
     * changes once assigned). A member without a code yet is only equal to itself.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Member)) {
            return false;
        }
        Member that = (Member) other;
        return memberCode != null && memberCode.equals(that.getMemberCode());
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(memberCode);
    }
}
