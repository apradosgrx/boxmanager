package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.MemberResponse;
import com.boxmanager.dto.PlanResponse;
import com.boxmanager.dto.SellPlanRequest;
import com.boxmanager.dto.UpgradeRequest;
import com.boxmanager.model.Membership;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.MembershipService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Membership pages (RECEPTIONIST): sell a plan, upgrade (the prorated charge is shown before the
 * receptionist confirms), freeze and unfreeze.
 */
@Controller
@RequestMapping("/members/{memberId}/membership")
public class MembershipWebController {

    private final MembershipService membershipService;
    private final MemberService memberService;
    private final Clock clock;

    public MembershipWebController(MembershipService membershipService, MemberService memberService, Clock clock) {
        this.membershipService = membershipService;
        this.memberService = memberService;
        this.clock = clock;
    }

    @GetMapping("/new")
    public String sellForm(@ActingUser Long actorId, @PathVariable Long memberId, Model model) {
        WebForms.formOrDefault(model, SellPlanRequest.class, () -> new SellPlanRequest(null, LocalDate.now(clock)));
        addMemberAndPlans(actorId, memberId, model);
        return "memberships/sell";
    }

    @PostMapping
    public String sell(@ActingUser Long actorId, @PathVariable Long memberId,
                       @Valid @ModelAttribute("form") SellPlanRequest form, BindingResult result,
                       Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addMemberAndPlans(actorId, memberId, model);
            return "memberships/sell";
        }
        Membership membership = membershipService.sellPlan(actorId, memberId, form.planId(), form.startDate());
        redirect.addFlashAttribute("successMessage", "Plan " + membership.getPlan().getName() + " sold, valid until "
                + membership.getEndDate() + ". The first month ("
                + WebFormat.euros(membership.getPlan().getMonthlyPrice()) + ") was invoiced.");
        return "redirect:/members/" + memberId;
    }

    /** Step 1: choose the new plan. Step 2 (newPlanId given): show the prorated charge and a confirm button. */
    @GetMapping("/upgrade")
    public String upgradePage(@ActingUser Long actorId, @PathVariable Long memberId,
                              @RequestParam(required = false) Long newPlanId, Model model) {
        List<PlanResponse> plans = addMemberAndPlans(actorId, memberId, model);
        if (newPlanId != null) {
            BigDecimal charge = membershipService.previewUpgrade(actorId, memberId, newPlanId);
            model.addAttribute("charge", charge);
            model.addAttribute("newPlan", plans.stream().filter(p -> p.id().equals(newPlanId)).findFirst().orElseThrow());
            model.addAttribute("form", new UpgradeRequest(newPlanId));
        }
        return "memberships/upgrade";
    }

    @PostMapping("/upgrade")
    public String upgrade(@ActingUser Long actorId, @PathVariable Long memberId,
                          @Valid @ModelAttribute("form") UpgradeRequest form, BindingResult result,
                          RedirectAttributes redirect) {
        if (result.hasErrors()) {
            redirect.addFlashAttribute("errorMessage", "Choose the new plan first.");
            return "redirect:/members/" + memberId + "/membership/upgrade";
        }
        BigDecimal charge = membershipService.upgrade(actorId, memberId, form.newPlanId());
        redirect.addFlashAttribute("successMessage", charge.signum() > 0
                ? "Plan upgraded. Prorated charge of " + WebFormat.euros(charge) + " invoiced."
                : "Plan changed. No charge for the rest of this period.");
        return "redirect:/members/" + memberId;
    }

    @PostMapping("/freeze")
    public String freeze(@ActingUser Long actorId, @PathVariable Long memberId, RedirectAttributes redirect) {
        membershipService.freeze(actorId, memberId);
        redirect.addFlashAttribute("successMessage", "Membership frozen: the member cannot book new classes.");
        return "redirect:/members/" + memberId;
    }

    /** The front desk cancels the membership for a client: it runs to its end date and does not renew. */
    @PostMapping("/cancel")
    public String cancel(@ActingUser Long actorId, @PathVariable Long memberId,
                         @RequestParam(required = false) String reason, RedirectAttributes redirect) {
        Membership membership = membershipService.cancel(actorId, memberId, reason);
        redirect.addFlashAttribute("successMessage", "Membership cancelled: it works until " + membership.getEndDate()
                + " and will not renew. The client was told by e-mail.");
        return "redirect:/members/" + memberId;
    }

    @PostMapping("/resume")
    public String resume(@ActingUser Long actorId, @PathVariable Long memberId, RedirectAttributes redirect) {
        membershipService.resume(actorId, memberId);
        redirect.addFlashAttribute("successMessage", "Cancellation taken back: the membership renews again.");
        return "redirect:/members/" + memberId;
    }

    @PostMapping("/unfreeze")
    public String unfreeze(@ActingUser Long actorId, @PathVariable Long memberId, RedirectAttributes redirect) {
        membershipService.unfreeze(actorId, memberId);
        redirect.addFlashAttribute("successMessage", "Membership unfrozen: the member can book again.");
        return "redirect:/members/" + memberId;
    }

    private List<PlanResponse> addMemberAndPlans(Long actorId, Long memberId, Model model) {
        List<PlanResponse> plans = membershipService.listPlans(actorId).stream().map(PlanResponse::from).toList();
        model.addAttribute("member", MemberResponse.from(memberService.get(actorId, memberId)));
        model.addAttribute("plans", plans);
        return plans;
    }
}
