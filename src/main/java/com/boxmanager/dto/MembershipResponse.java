package com.boxmanager.dto;

import com.boxmanager.model.Membership;

import java.time.LocalDate;

public record MembershipResponse(Long id, PlanResponse plan, LocalDate startDate, LocalDate endDate,
                                 int classesUsed, boolean frozen, boolean quotaLeft, boolean autoRenew,
                                 boolean cancelled, String cancelReason) {

    public static MembershipResponse from(Membership membership) {
        return new MembershipResponse(membership.getId(), PlanResponse.from(membership.getPlan()),
                membership.getStartDate(), membership.getEndDate(), membership.getClassesUsed(),
                membership.isFrozen(), membership.hasQuotaLeft(), membership.isAutoRenew(), membership.isCancelled(),
                membership.getCancelReason());
    }
}
