package com.boxmanager.dto;

import com.boxmanager.model.ClassPack;
import com.boxmanager.model.DropIn;
import com.boxmanager.model.MembershipPlan;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlanResponse(Long id, String name, String type, BigDecimal monthlyPrice, Integer credits) {

    public static PlanResponse from(MembershipPlan plan) {
        Integer credits = plan instanceof ClassPack pack ? pack.getCredits()
                : plan instanceof DropIn ? 1 : null;
        return new PlanResponse(plan.getId(), plan.getName(), typeOf(plan), plan.getMonthlyPrice(), credits);
    }

    public static String typeOf(MembershipPlan plan) {
        if (plan instanceof ClassPack) {
            return "CLASS_PACK";
        }
        if (plan instanceof DropIn) {
            return "DROP_IN";
        }
        return "MONTHLY_UNLIMITED";
    }
}
