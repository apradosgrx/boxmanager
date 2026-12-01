package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.CancelMembershipRequest;
import com.boxmanager.dto.MembershipResponse;
import com.boxmanager.dto.PlanResponse;
import com.boxmanager.dto.SellPlanRequest;
import com.boxmanager.dto.UpgradeQuoteResponse;
import com.boxmanager.dto.UpgradeRequest;
import com.boxmanager.service.MembershipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Memberships")
public class MembershipController {

    private final MembershipService membershipService;

    public MembershipController(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    @GetMapping("/plans")
    public List<PlanResponse> plans(@ActingUser Long actorId) {
        return membershipService.listPlans(actorId).stream().map(PlanResponse::from).toList();
    }

    @PostMapping("/members/{memberId}/membership")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Sell a plan to a member (RECEPTIONIST); the monthly price is invoiced")
    public MembershipResponse sell(@ActingUser Long actorId, @PathVariable Long memberId,
                                   @Valid @RequestBody SellPlanRequest request) {
        return MembershipResponse.from(
                membershipService.sellPlan(actorId, memberId, request.planId(), request.startDate()));
    }

    @GetMapping("/members/{memberId}/membership/upgrade-quote")
    @Operation(summary = "Preview the prorated upgrade charge without changing anything")
    public UpgradeQuoteResponse quote(@ActingUser Long actorId, @PathVariable Long memberId,
                                      @RequestParam Long newPlanId) {
        BigDecimal charge = membershipService.previewUpgrade(actorId, memberId, newPlanId);
        return new UpgradeQuoteResponse(memberId, newPlanId, charge, false);
    }

    @PostMapping("/members/{memberId}/membership/upgrade")
    @Operation(summary = "Upgrade the plan; charge = new price × days left / days in month (HALF_UP)")
    public UpgradeQuoteResponse upgrade(@ActingUser Long actorId, @PathVariable Long memberId,
                                        @Valid @RequestBody UpgradeRequest request) {
        BigDecimal charge = membershipService.upgrade(actorId, memberId, request.newPlanId());
        return new UpgradeQuoteResponse(memberId, request.newPlanId(), charge, true);
    }

    @PostMapping("/members/{memberId}/membership/freeze")
    @Operation(summary = "Freeze the membership (RECEPTIONIST): the member cannot book until it is unfrozen")
    public MembershipResponse freeze(@ActingUser Long actorId, @PathVariable Long memberId) {
        return MembershipResponse.from(membershipService.freeze(actorId, memberId));
    }

    @PostMapping("/members/{memberId}/membership/cancel")
    @Operation(summary = "Cancel the membership (RECEPTIONIST, or the client for themself): it keeps working until its "
            + "end date and does not renew")
    public MembershipResponse cancel(@ActingUser Long actorId, @PathVariable Long memberId,
                                     @Valid @RequestBody(required = false) CancelMembershipRequest request) {
        return MembershipResponse.from(membershipService.cancel(actorId, memberId,
                request == null ? null : request.reason()));
    }

    @PostMapping("/members/{memberId}/membership/resume")
    @Operation(summary = "Take a cancellation back while the plan still runs (RECEPTIONIST, or the client)")
    public MembershipResponse resume(@ActingUser Long actorId, @PathVariable Long memberId) {
        return MembershipResponse.from(membershipService.resume(actorId, memberId));
    }

    @PostMapping("/members/{memberId}/membership/unfreeze")
    @Operation(summary = "Unfreeze the membership (RECEPTIONIST): the member can book again")
    public MembershipResponse unfreeze(@ActingUser Long actorId, @PathVariable Long memberId) {
        return MembershipResponse.from(membershipService.unfreeze(actorId, memberId));
    }
}
