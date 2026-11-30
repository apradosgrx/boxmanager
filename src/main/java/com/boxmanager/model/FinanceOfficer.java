package com.boxmanager.model;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/**
 * Finance: invoices, payments, coach pay and the audit log. Role: {@link Role#FINANCE}.
 */
@Entity
@DiscriminatorValue("FINANCE")
public class FinanceOfficer extends Person {

    protected FinanceOfficer() {
        // required by JPA
    }

    public FinanceOfficer(String firstName, String lastName, String email, String phone) {
        super(firstName, lastName, email, phone);
    }

    @Override
    public Role getRole() {
        return Role.FINANCE;
    }

    @Override
    public String getRoleDescription() {
        return "Finance: records payments, follows up invoices and calculates coach pay.";
    }

    @Override
    public boolean canManageBilling() {
        return true;
    }

    /** e.g. "Fiona Fischer <fiona@boxmanager.test> (finance)". */
    @Override
    public String toString() {
        return super.toString() + " (finance)";
    }
}
