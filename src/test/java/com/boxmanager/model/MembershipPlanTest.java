package com.boxmanager.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MembershipPlanTest {

    @Test
    void proratedPrice_15DaysLeftOf30_for90EurPlan_returns45() {
        // Arrange
        MembershipPlan plan = new MonthlyUnlimited("Unlimited", new BigDecimal("90.00"));

        // Act
        BigDecimal charge = plan.proratedPrice(15, 30);

        // Assert
        assertThat(charge).isEqualByComparingTo("45.00");
        assertThat(charge.scale()).isEqualTo(2);
    }

    @Test
    void proratedPrice_roundsHalfUpToTwoDecimals() {
        // Arrange: 1.00 × 1 / 8 = 0.125, which must round up to 0.13 (not banker's rounding to 0.12)
        MembershipPlan plan = new MonthlyUnlimited("Cheap", new BigDecimal("1.00"));

        // Act
        BigDecimal charge = plan.proratedPrice(1, 8);

        // Assert
        assertThat(charge).isEqualByComparingTo("0.13");
    }

    @Test
    void proratedPrice_daysLeftOutOfRange_throws() {
        MembershipPlan plan = new MonthlyUnlimited("Unlimited", new BigDecimal("90.00"));

        assertThatThrownBy(() -> plan.proratedPrice(31, 30))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> plan.proratedPrice(-1, 30))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void constructor_nonPositivePrice_throws() {
        assertThatThrownBy(() -> new MonthlyUnlimited("Free", BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void classPack_hasQuotaLeftUntilCreditsAreUsed() {
        MembershipPlan pack = new ClassPack("10 pack", new BigDecimal("80.00"), 10);

        assertThat(pack.hasQuotaLeft(9)).isTrue();
        assertThat(pack.hasQuotaLeft(10)).isFalse();
    }

    @Test
    void dropIn_allowsExactlyOneClass() {
        MembershipPlan dropIn = new DropIn("Drop-in", new BigDecimal("15.00"));

        assertThat(dropIn.hasQuotaLeft(0)).isTrue();
        assertThat(dropIn.hasQuotaLeft(1)).isFalse();
    }

    @Test
    void monthlyUnlimited_alwaysHasQuota() {
        MembershipPlan unlimited = new MonthlyUnlimited("Unlimited", new BigDecimal("90.00"));

        assertThat(unlimited.hasQuotaLeft(500)).isTrue();
    }

    @Test
    void classPack_zeroCredits_throws() {
        assertThatThrownBy(() -> new ClassPack("Empty", new BigDecimal("10.00"), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
