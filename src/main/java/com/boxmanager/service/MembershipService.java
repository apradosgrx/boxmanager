package com.boxmanager.service;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.PlanNotFoundException;
import com.boxmanager.exception.UnauthorizedActionException;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.MembershipPlan;
import com.boxmanager.model.Person;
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
    private final WaitlistService waitlist;
    private final AuditService audit;
    private final AccessControl access;
    private final Clock clock;

    public MembershipService(MemberRepository members, MembershipPlanRepository plans, MemberService memberService,
                             InvoiceService invoiceService, WaitlistService waitlist, AuditService audit,
                             AccessControl access, Clock clock) {
        this.members = members;
        this.plans = plans;
        this.memberService = memberService;
        this.invoiceService = invoiceService;
        this.waitlist = waitlist;
        this.audit = audit;
        this.access = access;
        this.clock = clock;
    }

    /**
     * Starts a one-month membership on the plan and invoices the monthly price. The front desk can sell to
     * any member; a client can only buy a plan for themself (on the sign-up page or on "My account").
     * With the new credits the client may now get a spot from a waitlist they are on.
     */
    public Membership sellPlan(Long actorId, Long memberId, Long planId, LocalDate startDate) {
        Person actor = access.require(actorId, Role.RECEPTIONIST, Role.CLIENT);
        Member member = memberService.findMember(memberId);
        if (!actor.canBookFor(member)) {
            throw new UnauthorizedActionException("A client can only buy a plan for themself");
        }
        MembershipPlan plan = findPlan(planId);
        if (actor.getRole() == Role.CLIENT) {
            requireNoActivePlan(member);
        }
        LocalDate start = startDate == null ? LocalDate.now(clock) : startDate;
        Membership membership = new Membership(plan, start, start.plusMonths(1).minusDays(1));
        member.setMembership(membership);
        members.save(member);
        invoiceService.createInvoice(actor.getAuditName(), member, plan.getMonthlyPrice(), "plan " + plan.getName());
        waitlist.retryFor(member);
        return membership;
    }

    /**
     * A client may buy a new plan only when they have none, it has ended, or its classes are used up.
     * To change a plan that is still running, the front desk does an upgrade (prorated).
     */
    private void requireNoActivePlan(Member member) {
        Membership current = member.getMembership();
        if (current != null && !current.isExpiredOn(LocalDate.now(clock)) && current.hasQuotaLeft()) {
            throw new InvalidRequestException("You already have an active plan (valid until " + current.getEndDate()
                    + "). You can buy a new one when it ends or its classes are used up; to change it now, ask the front desk.");
        }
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
        Person actor = access.require(actorId, Role.RECEPTIONIST);
        Member member = memberService.findMember(memberId);
        Membership membership = requireMembership(member);
        MembershipPlan oldPlan = membership.getPlan();
        MembershipPlan newPlan = findPlan(newPlanId);
        BigDecimal charge = membership.upgrade(newPlan, LocalDate.now(clock));
        members.save(member);
        if (charge.signum() > 0) {
            invoiceService.createInvoice(actor.getAuditName(), member, charge, "upgrade to " + newPlan.getName());
        }
        waitlist.retryFor(member);
        audit.record(actor.getAuditName(), "PLAN_UPGRADED", "Membership of " + member.getMemberCode(),
                oldPlan.getName() + " " + oldPlan.getMonthlyPrice() + " EUR/month",
                newPlan.getName() + " " + newPlan.getMonthlyPrice() + " EUR/month, prorated charge " + charge);
        return charge;
    }

    /** Pauses the plan: the front desk for anyone, a client for themself. */
    public Membership freeze(Long actorId, Long memberId) {
        Person actor = access.require(actorId, Role.RECEPTIONIST, Role.CLIENT);
        Member member = memberService.findMember(memberId);
        requireCanBookFor(actor, member);
        Membership membership = requireMembership(member);
        membership.freeze();
        members.save(member);
        return membership;
    }

    /** Re-activates a frozen membership (RECEPTIONIST); the member can book again if quota is left. */
    public Membership unfreeze(Long actorId, Long memberId) {
        Person actor = access.require(actorId, Role.RECEPTIONIST, Role.CLIENT);
        Member member = memberService.findMember(memberId);
        requireCanBookFor(actor, member);
        Membership membership = requireMembership(member);
        membership.unfreeze();
        members.save(member);
        waitlist.retryFor(member);
        return membership;
    }

    @Transactional(readOnly = true)
    public List<MembershipPlan> listPlans(Long actorId) {
        access.requireActor(actorId);
        return plans.findAll();
    }

    private static void requireCanBookFor(Person actor, Member member) {
        if (!actor.canBookFor(member)) {
            throw new UnauthorizedActionException("A client can only change their own plan");
        }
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
