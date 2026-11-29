package com.boxmanager.model;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

import java.math.BigDecimal;

/** A plan that gives a fixed number of class credits per month. */
@Entity
@DiscriminatorValue("CLASS_PACK")
public class ClassPack extends MembershipPlan {

    @Column(name = "credits")
    private int credits;

    protected ClassPack() {
        // required by JPA
    }

    public ClassPack(String name, BigDecimal monthlyPrice, int credits) {
        super(name, monthlyPrice);
        if (credits < 1) {
            throw new IllegalArgumentException("credits must be at least 1");
        }
        this.credits = credits;
    }

    public int getCredits() {
        return credits;
    }

    @Override
    public boolean hasQuotaLeft(int classesUsed) {
        return classesUsed < credits;
    }

    @Override
    public String toString() {
        return super.toString() + ", " + credits + " classes";
    }
}
