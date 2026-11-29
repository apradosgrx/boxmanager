package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.CoachPayRequest;
import com.boxmanager.dto.CoachPayResponse;
import com.boxmanager.dto.CoachResponse;
import com.boxmanager.model.PayRuleType;
import com.boxmanager.service.CoachPayService;
import com.boxmanager.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

/**
 * Coach pay page (FINANCE). Choose the pay rule (per class / per attendee) and its rate, a coach
 * and a date range; CoachPayService returns every session in the range: eligible ones with their
 * amount, ineligible ones (not completed, attendance not confirmed, cancelled) with the reason.
 * <p>
 * The calculation is a POST because the service writes the rule that was applied to the audit log.
 * A rate of zero or less is rejected by the pay rule itself (InvalidPaymentRuleException → red alert).
 */
@Controller
@RequestMapping("/coach-pay")
public class CoachPayWebController {

    private static final int DEFAULT_RANGE_DAYS = 30;
    private static final BigDecimal DEFAULT_RATE = new BigDecimal("3.00");

    private final CoachPayService coachPayService;
    private final ScheduleService scheduleService;
    private final Clock clock;

    public CoachPayWebController(CoachPayService coachPayService, ScheduleService scheduleService, Clock clock) {
        this.coachPayService = coachPayService;
        this.scheduleService = scheduleService;
        this.clock = clock;
    }

    @GetMapping
    public String form(@ActingUser Long actorId, Model model) {
        LocalDate today = LocalDate.now(clock);
        WebForms.formOrDefault(model, CoachPayRequest.class, () -> new CoachPayRequest(PayRuleType.PER_ATTENDEE,
                DEFAULT_RATE, null, today.minusDays(DEFAULT_RANGE_DAYS), today));
        addFormOptions(actorId, model);
        return "coach-pay/index";
    }

    @PostMapping
    public String calculate(@ActingUser Long actorId, @Valid @ModelAttribute(WebForms.FORM) CoachPayRequest form,
                            BindingResult result, Model model) {
        addFormOptions(actorId, model);
        if (!result.hasErrors()) {
            model.addAttribute("report", CoachPayResponse.from(coachPayService.calculateForCoach(actorId,
                    form.ruleType(), form.rate(), form.coachId(), form.from(), form.to())));
        }
        return "coach-pay/index";
    }

    private void addFormOptions(Long actorId, Model model) {
        model.addAttribute("coaches", scheduleService.listCoaches(actorId).stream().map(CoachResponse::from).toList());
        model.addAttribute("ruleTypes", PayRuleType.values());
    }
}
