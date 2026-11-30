package com.boxmanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * toString() overrides (with super.toString() chaining and dynamic binding) and equals()/hashCode()
 * based on each class's unique business code.
 */
class ToStringAndEqualsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 6, 15);

    private static Member member(String first, long sequence) {
        Member member = new Member(first, "Gomez", first.toLowerCase() + "@example.com", null);
        member.assignMemberCode(sequence);
        return member;
    }

    // ---------- toString() ----------

    @Test
    void memberToString_showsCodeAndPersonDetails() {
        // Arrange
        Member laura = member("Laura", 1);

        // Act
        String text = laura.toString();

        // Assert: "MEM-0001 " + Person.toString()
        assertThat(text).isEqualTo("MEM-0001 Laura Gomez <laura@example.com>");
    }

    @Test
    void coachToString_addsSpecialtyToPersonToString() {
        Coach ana = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);

        assertThat(ana.toString()).isEqualTo("Ana Ruiz <ana@boxmanager.test> (HYROX coach)");
    }

    @Test
    void planToString_dependsOnTheRealSubclass() {
        // Arrange: variables of the abstract type, objects of the subclasses (dynamic binding)
        MembershipPlan pack = new ClassPack("10-Class Pack", new BigDecimal("70"), 10);
        MembershipPlan dropIn = new DropIn("Drop-In", new BigDecimal("15.00"));
        MembershipPlan unlimited = new MonthlyUnlimited("Unlimited", new BigDecimal("90.00"));

        // Act + Assert
        assertThat(pack.toString()).isEqualTo("10-Class Pack (€70.00/month), 10 classes");
        assertThat(dropIn.toString()).isEqualTo("Drop-In (€15.00/month), 1 class");
        assertThat(unlimited.toString()).isEqualTo("Unlimited (€90.00/month), unlimited classes");
    }

    @Test
    void performanceRecordToString_usesTheSubclassSummary() {
        Coach marco = new Coach("Marco", "Lee", "marco@boxmanager.test", null, Specialty.STRENGTH);
        PerformanceRecord squat = new StrengthRecord(member("Diego", 2), marco, DAY, "Back Squat",
                new BigDecimal("100"), 5);

        assertThat(squat.toString()).isEqualTo("2026-06-15 MEM-0002: Back Squat 100 kg x 5");
    }

    @Test
    void invoiceToString_showsAmountOutstandingAndDueDate() {
        Invoice invoice = new Invoice("INV-00002", member("Diego", 2), new BigDecimal("70.00"), DAY, DAY.plusDays(14));
        invoice.recordPayment(new BigDecimal("40.00"), DAY);

        assertThat(invoice.toString()).isEqualTo("INV-00002 for MEM-0002: €70.00, outstanding €30.00, due 2026-06-29");
        assertThat(invoice.getPayments().get(0).toString()).isEqualTo("€40.00 paid on 2026-06-15");
    }

    @Test
    void bookingToString_showsWaitlistPosition() {
        Coach ana = new Coach("Ana", "Ruiz", "ana@boxmanager.test", null, Specialty.HYROX);
        ClassSession session = new ClassSession(Specialty.HYROX, ana, "Room A", LocalDateTime.of(2026, 6, 16, 7, 0), 60, 2);

        Booking booking = Booking.waitlisted(member("Sofia", 3), session, 1, DAY.atTime(8, 0));

        assertThat(booking.toString()).contains("MEM-0003", "WAITLISTED #1");
        assertThat(session.toString()).contains("HYROX session", "Room A", "Ana Ruiz", "0/2 booked", "SCHEDULED");
    }

    @Test
    void staffToString_addsTheRoleAndNeverShowsThePasswordHash() {
        FinanceOfficer fiona = new FinanceOfficer("Fiona", "Fischer", "fiona@boxmanager.test", null);
        fiona.assignLogin("finance", "$2a$10$secret-hash");

        assertThat(fiona.toString()).isEqualTo("Fiona Fischer <fiona@boxmanager.test> (finance)")
                .doesNotContain("secret-hash");
    }

    // ---------- equals() / hashCode() ----------

    @Test
    void invoiceEquals_sameCode_isEqualWithSameHashCode() {
        Invoice first = new Invoice("INV-00001", member("Laura", 1), new BigDecimal("90.00"), DAY, DAY.plusDays(14));
        Invoice sameCode = new Invoice("INV-00001", member("Laura", 1), new BigDecimal("90.00"), DAY, DAY.plusDays(14));

        assertThat(first).isEqualTo(sameCode);
        assertThat(first.hashCode()).isEqualTo(sameCode.hashCode());
    }

    @Test
    void invoiceEquals_differentCodeNullOrOtherType_isNotEqual() {
        Invoice invoice = new Invoice("INV-00001", member("Laura", 1), new BigDecimal("90.00"), DAY, DAY.plusDays(14));
        Invoice other = new Invoice("INV-00002", member("Laura", 1), new BigDecimal("90.00"), DAY, DAY.plusDays(14));

        assertThat(invoice).isNotEqualTo(other);
        assertThat(invoice.equals(null)).isFalse();
        assertThat(invoice.equals("INV-00001")).isFalse();
    }

    @Test
    void memberEquals_sameMemberCode_isEqual() {
        assertThat(member("Laura", 1)).isEqualTo(member("Laura", 1)).isNotEqualTo(member("Laura", 2));
    }

    @Test
    void memberEquals_withoutCode_onlyEqualToItself() {
        // Arrange: two members that were not registered yet (no member code)
        Member first = new Member("Eva", "Park", "eva@example.com", null);
        Member second = new Member("Eva", "Park", "eva@example.com", null);

        // Act + Assert
        assertThat(first).isEqualTo(first).isNotEqualTo(second);
    }

    @Test
    void staffEquals_isIdentityBased_sinceStaffHaveNoBusinessCode() {
        Receptionist rita = new Receptionist("Rita", "Reyes", "rita@boxmanager.test", null);
        Receptionist sameDetails = new Receptionist("Rita", "Reyes", "rita@boxmanager.test", null);

        assertThat(rita).isEqualTo(rita).isNotEqualTo(sameDetails);
    }
}
