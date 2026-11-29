package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.PlanNotFoundException;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.Role;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.MembershipPlanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/** Selling, upgrading (prorated) and freezing memberships. */
@Service
@Transactional
public class MembershipService {

    private final MemberRepository members;
    private final MembershipPlanRepository plans;
    private final MemberService memberService;
    private final InvoiceService invoiceService;
    private final AuditService audit;
    private final AccessControl access;
    private final Clock clock;

    public MembershipService(MemberRepository members, MembershipPlanRepository plans, MemberService memberService,
                             InvoiceService invoiceService, AuditService audit, AccessControl access, Clock clock) {
        this.members = members;
        this.plans = plans;
        this.memberService = memberService;
        this.invoiceService = invoiceService;
        this.audit = audit;
        this.access = access;
        this.clock = clock;
    }

    /** Starts a one-month membership on the plan and invoices the monthly price. */
    public Membership sellPlan(Long actorId, Long memberId, Long planId, LocalDate startDate) {
        AppUser actor = access.require(actorId, Role.RECEPTIONIST);
        Member member = memberService.findMember(memberId);
        MembershipPlan plan = findPlan(planId);
        LocalDate start = startDate == null ? LocalDate.now(clock) : startDate;
        Membership membership = new Membership(plan, start, start.plusMonths(1).minusDays(1));
        member.setMembership(membership);
        members.save(member);
        invoiceService.createInvoice(actor.getUsername(), member, plan.getMonthlyPrice(), "plan " + plan.getName());
        return membership;
    }

    /** The prorated charge for an upgrade, shown before the receptionist confirms. Changes nothing. */
    @Transactional(readOnly = true)
    public BigDecimal previewUpgrade(Long actorId, Long memberId, Long newPlanId) {
        access.require(actorId, Role.RECEPTIONIST);
        Membership membership = requireMembership(memberService.findMember(memberId));
        return membership.previewUpgradeCharge(findPlan(newPlanId), LocalDate.now(clock));
    }

    /** Switches plan, invoices the prorated charge and audits the price change. Returns the charge. */
    public BigDecimal upgrade(Long actorId, Long memberId, Long newPlanId) {
        AppUser actor = access.require(actorId, Role.RECEPTIONIST);
        Member member = memberService.findMember(memberId);
        Membership membership = requireMembership(member);
        MembershipPlan oldPlan = membership.getPlan();
        MembershipPlan newPlan = findPlan(newPlanId);
        BigDecimal charge = membership.upgrade(newPlan, LocalDate.now(clock));
        members.save(member);
        if (charge.signum() > 0) {
            invoiceService.createInvoice(actor.getUsername(), member, charge, "upgrade to " + newPlan.getName());
        }
        audit.record(actor.getUsername(), "PLAN_UPGRADED", "Membership of " + member.getMemberCode(),
                oldPlan.getName() + " " + oldPlan.getMonthlyPrice() + " EUR/month",
                newPlan.getName() + " " + newPlan.getMonthlyPrice() + " EUR/month, prorated charge " + charge);
        return charge;
    }

    public Membership freeze(Long actorId, Long memberId) {
        access.require(actorId, Role.RECEPTIONIST);
        Member member = memberService.findMember(memberId);
        Membership membership = requireMembership(member);
        membership.freeze();
        members.save(member);
        return membership;
    }

    /** Re-activates a frozen membership (RECEPTIONIST); the member can book again if quota is left. */
    public Membership unfreeze(Long actorId, Long memberId) {
        access.require(actorId, Role.RECEPTIONIST);
        Member member = memberService.findMember(memberId);
        Membership membership = requireMembership(member);
        membership.unfreeze();
        members.save(member);
        return membership;
    }

    @Transactional(readOnly = true)
    public List<MembershipPlan> listPlans(Long actorId) {
        access.requireActor(actorId);
        return plans.findAll();
    }

    private Membership requireMembership(Member member) {
        Membership membership = member.getMembership();
        if (membership == null) {
            throw new InvalidRequestException(member.getFullName() + " has no membership");
        }
        return membership;
    }

    private MembershipPlan findPlan(Long planId) {
        return plans.findById(planId)
                .orElseThrow(() -> new PlanNotFoundException("Plan not found: " + planId));
    }
}
