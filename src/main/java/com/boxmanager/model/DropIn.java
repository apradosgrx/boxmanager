package com.boxmanager.model;

import jakarta.persistence.Entity;
import jakarta.persistence.DiscriminatorValue;

import java.math.BigDecimal;

/** A single-class plan: one credit, then the membership is used up. */
@Entity
@DiscriminatorValue("DROP_IN")
public class DropIn extends MembershipPlan {

    protected DropIn() {
        // required by JPA
    }

    public DropIn(String name, BigDecimal monthlyPrice) {
        super(name, monthlyPrice);
    }

    @Override
    public boolean hasQuotaLeft(int classesUsed) {
        return classesUsed < 1;
    }

    @Override
    public boolean isRecurring() {
        return false;
    }

    @Override
    public String toString() {
        return super.toString() + ", 1 class";
    }
}
