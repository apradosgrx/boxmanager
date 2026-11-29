package com.boxmanager.model;

import jakarta.persistence.Entity;
import jakarta.persistence.DiscriminatorValue;

import java.math.BigDecimal;

@Entity
@DiscriminatorValue("MONTHLY_UNLIMITED")
public class MonthlyUnlimited extends MembershipPlan {

    protected MonthlyUnlimited() {
        // required by JPA
    }

    public MonthlyUnlimited(String name, BigDecimal monthlyPrice) {
        super(name, monthlyPrice);
    }

    @Override
    public boolean hasQuotaLeft(int classesUsed) {
        return true;
    }

    @Override
    public String toString() {
        return super.toString() + ", unlimited classes";
    }
}
