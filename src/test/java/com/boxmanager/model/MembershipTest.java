package com.boxmanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MembershipTest {

    @Test
    void consumeCredit_incrementsClassesUsed() {
        // Arrange
        Membership membership = new Membership(
                new ClassPack("5 pack", new BigDecimal("50.00"), 5),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));

        // Act
        membership.consumeCredit();

        // Assert
        assertThat(membership.getClassesUsed()).isEqualTo(1);
    }

    @Test
    void consumeCredit_noQuotaLeft_throws() {
        Membership membership = new Membership(
                new DropIn("Drop-in", new BigDecimal("15.00")),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));
        membership.consumeCredit();

        assertThatThrownBy(membership::consumeCredit)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void consumeCredit_whenFrozen_throws() {
        Membership membership = new Membership(
                new MonthlyUnlimited("Unlimited", new BigDecimal("90.00")),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));
        membership.freeze();

        assertThatThrownBy(membership::consumeCredit)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unfreeze_afterFreeze_allowsConsumingCreditsAgain() {
        Membership membership = new Membership(
                new MonthlyUnlimited("Unlimited", new BigDecimal("90.00")),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));
        membership.freeze();

        membership.unfreeze();
        membership.consumeCredit();

        assertThat(membership.isFrozen()).isFalse();
        assertThat(membership.getClassesUsed()).isEqualTo(1);
    }

    @Test
    void upgrade_with15DaysLeftInJune_returnsProratedCharge45AndSwitchesPlan() {
        // Arrange: June has 30 days; the membership ends June 30, so on June 15 there are 15 days left
        Membership membership = new Membership(
                new MonthlyUnlimited("Basic", new BigDecimal("60.00")),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));
        MembershipPlan newPlan = new MonthlyUnlimited("Premium", new BigDecimal("90.00"));

        // Act
        BigDecimal charge = membership.upgrade(newPlan, LocalDate.of(2026, 6, 15));

        // Assert
        assertThat(charge).isEqualByComparingTo("45.00");
        assertThat(membership.getPlan()).isSameAs(newPlan);
    }

    @Test
    void upgrade_afterEndDate_chargesZero() {
        Membership membership = new Membership(
                new MonthlyUnlimited("Basic", new BigDecimal("60.00")),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));

        BigDecimal charge = membership.upgrade(
                new MonthlyUnlimited("Premium", new BigDecimal("90.00")), LocalDate.of(2026, 7, 5));

        assertThat(charge).isEqualByComparingTo("0.00");
    }

    @Test
    void constructor_endBeforeStart_throws() {
        assertThatThrownBy(() -> new Membership(
                new MonthlyUnlimited("Basic", new BigDecimal("60.00")),
                LocalDate.of(2026, 6, 30), LocalDate.of(2026, 6, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
