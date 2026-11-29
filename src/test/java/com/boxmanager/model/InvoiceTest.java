package com.boxmanager.model;

import com.boxmanager.exception.InvalidPaymentRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvoiceTest {

    private final Member member = new Member("Luis", "Diaz", "luis@boxmanager.test", null);
    private final LocalDate issued = LocalDate.of(2026, 6, 1);
    private final LocalDate due = LocalDate.of(2026, 6, 15);

    @Test
    void outstanding_afterPartialPayment_isAmountMinusPaid() {
        // Arrange
        Invoice invoice = new Invoice("INV-001", member, new BigDecimal("90.00"), issued, due);

        // Act
        invoice.recordPayment(new BigDecimal("30.00"), LocalDate.of(2026, 6, 5));

        // Assert
        assertThat(invoice.getPaidTotal()).isEqualByComparingTo("30.00");
        assertThat(invoice.outstanding()).isEqualByComparingTo("60.00");
    }

    @Test
    void outstanding_afterFullPayment_isZero() {
        Invoice invoice = new Invoice("INV-002", member, new BigDecimal("5.00"), issued, due);

        invoice.recordPayment(new BigDecimal("5.00"), LocalDate.of(2026, 6, 2));

        assertThat(invoice.outstanding()).isEqualByComparingTo("0.00");
        assertThat(invoice.isOverdue(LocalDate.of(2026, 7, 1))).isFalse();
    }

    @Test
    void isOverdue_unpaidAfterDueDate_isTrue() {
        Invoice invoice = new Invoice("INV-003", member, new BigDecimal("5.00"), issued, due);

        assertThat(invoice.isOverdue(LocalDate.of(2026, 6, 15))).isFalse();
        assertThat(invoice.isOverdue(LocalDate.of(2026, 6, 16))).isTrue();
    }

    @Test
    void recordPayment_exceedingOutstanding_throws() {
        Invoice invoice = new Invoice("INV-004", member, new BigDecimal("10.00"), issued, due);

        assertThatThrownBy(() -> invoice.recordPayment(new BigDecimal("10.01"), issued))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recordPayment_zeroAmount_throws() {
        Invoice invoice = new Invoice("INV-005", member, new BigDecimal("10.00"), issued, due);

        assertThatThrownBy(() -> invoice.recordPayment(BigDecimal.ZERO, issued))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_dueBeforeIssue_throws() {
        assertThatThrownBy(() -> new Invoice("INV-006", member, new BigDecimal("10.00"), due, issued))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void coachPayRule_perAttendee_3EurTimes12Attendees_is36() {
        // Arrange: a completed session with 12 attendees
        Coach coach = new Coach("Mo", "Lee", "mo@boxmanager.test", null, Specialty.STRENGTH);
        ClassSession session = new ClassSession(Specialty.STRENGTH, coach, "Room B",
                java.time.LocalDateTime.of(2026, 6, 10, 18, 0), 60, 20);
        for (int i = 0; i < 12; i++) {
            session.reserveSpot();
        }
        session.markCompleted();
        session.confirmAttendance(12);

        // Act
        BigDecimal pay = new PerAttendeeRule(new BigDecimal("3")).calculate(session);

        // Assert
        assertThat(pay).isEqualByComparingTo("36.00");
    }

    @Test
    void coachPayRule_perClass_returnsFlatFee() {
        Coach coach = new Coach("Mo", "Lee", "mo@boxmanager.test", null, Specialty.STRENGTH);
        ClassSession session = new ClassSession(Specialty.STRENGTH, coach, "Room B",
                java.time.LocalDateTime.of(2026, 6, 10, 18, 0), 60, 20);

        BigDecimal pay = new PerClassRule(new BigDecimal("40")).calculate(session);

        assertThat(pay).isEqualByComparingTo("40.00");
    }

    @Test
    void coachPayRule_nonPositiveRate_throwsInvalidPaymentRule() {
        assertThatThrownBy(() -> new PerClassRule(BigDecimal.ZERO))
                .isInstanceOf(InvalidPaymentRuleException.class);
        assertThatThrownBy(() -> new PerAttendeeRule(new BigDecimal("-2")))
                .isInstanceOf(InvalidPaymentRuleException.class);
    }
}
