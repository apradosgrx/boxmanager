package com.boxmanager.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * A client of the gym (a "member"). Clients register themselves on the website or at the front desk,
 * buy a plan and book classes. Role: {@link Role#CLIENT}.
 */
@Entity
@DiscriminatorValue("CLIENT")
public class Member extends Person {

    /** Business code such as MEM-0001. Assigned once, never changed. (Nullable only because of the shared table.) */
    @Column(unique = true, updatable = false)
    private String memberCode;

    /** Never null for a client (starts at zero). Nullable in the table only because staff rows share it. */
    @Column
    private BigDecimal balance = BigDecimal.ZERO;

    /** Null (the default for old rows) means "yes". Nullable only because staff rows share the table. */
    @Column
    private Boolean remindersEnabled;

    /** Null means "no": the client appears on the gym leaderboard only if they chose to. */
    @Column
    private Boolean showOnLeaderboard;

    /** The version of the liability waiver the client accepted (see {@link Waiver}); null = never accepted. */
    @Column(length = 20)
    private String waiverVersion;

    @Column
    private LocalDateTime waiverSignedAt;

    /** How it was signed: online, or on paper at the front desk. */
    @Column(length = 60)
    private String waiverChannel;

    @Column
    private LocalDateTime privacyConsentAt;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "membership_id")
    private Membership membership;

    protected Member() {
        // required by JPA
    }

    public Member(String firstName, String lastName, String email, String phone) {
        super(firstName, lastName, email, phone);
    }

    @Override
    public Role getRole() {
        return Role.CLIENT;
    }

    @Override
    public String getRoleDescription() {
        return "Client: buys a plan, books classes and joins waitlists.";
    }

    /** A client may only book or cancel for themself. */
    @Override
    public boolean canBookFor(Member member) {
        return equals(member);
    }

    /** A client never sees the list of the other clients. */
    @Override
    public boolean canSeeAllClients() {
        return false;
    }

    /** A client sees only their own data. */
    @Override
    public boolean canViewMember(Member member) {
        return equals(member);
    }

    /** True when this booking is one of the client's own. */
    public boolean owns(Booking booking) {
        return booking != null && equals(booking.getMember());
    }

    /**
     * True when the membership lets the client book another class: they have a plan, it is not frozen
     * and credits are left. (Unpaid overdue invoices are checked by the services.)
     */
    public boolean canBookClasses() {
        return membership != null && !membership.isFrozen() && membership.hasQuotaLeft();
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

    /** Does the client want an e-mail reminder before each class? Yes unless they switched it off. */
    public boolean isRemindersEnabled() {
        return remindersEnabled == null || remindersEnabled;
    }

    public void setRemindersEnabled(boolean remindersEnabled) {
        this.remindersEnabled = remindersEnabled;
    }

    public boolean isShownOnLeaderboard() {
        return showOnLeaderboard != null && showOnLeaderboard;
    }

    public void setShowOnLeaderboard(boolean showOnLeaderboard) {
        this.showOnLeaderboard = showOnLeaderboard;
    }

    /** Records that the client accepted the current waiver (and, when asked, the data-protection notice). */
    public void signWaiver(LocalDateTime when, String channel, boolean privacyAccepted) {
        this.waiverVersion = Waiver.CURRENT_VERSION;
        this.waiverSignedAt = Objects.requireNonNull(when, "when is required");
        this.waiverChannel = Objects.requireNonNull(channel, "channel is required");
        if (privacyAccepted) {
            this.privacyConsentAt = when;
        }
    }

    /** True when the client accepted the waiver as it reads today; an older version no longer counts. */
    public boolean hasSignedCurrentWaiver() {
        return waiverSignedAt != null && Waiver.CURRENT_VERSION.equals(waiverVersion);
    }

    public LocalDateTime getWaiverSignedAt() {
        return waiverSignedAt;
    }

    public String getWaiverChannel() {
        return waiverChannel;
    }

    public LocalDateTime getPrivacyConsentAt() {
        return privacyConsentAt;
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
