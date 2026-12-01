package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.BookingResponse;
import com.boxmanager.dto.InvoiceResponse;
import com.boxmanager.dto.MemberResponse;
import com.boxmanager.dto.RegisterMemberRequest;
import com.boxmanager.model.Member;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.InvoiceService;
import com.boxmanager.service.MemberService;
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

import java.time.Clock;
import java.time.LocalDate;

/** Members pages (RECEPTIONIST): list with search, register form, member detail. */
@Controller
@RequestMapping("/members")
public class MemberWebController {

    private final MemberService memberService;
    private final BookingService bookingService;
    private final InvoiceService invoiceService;
    private final Clock clock;

    public MemberWebController(MemberService memberService, BookingService bookingService,
                               InvoiceService invoiceService, Clock clock) {
        this.memberService = memberService;
        this.bookingService = bookingService;
        this.invoiceService = invoiceService;
        this.clock = clock;
    }

    @GetMapping
    public String list(@ActingUser Long actorId, @RequestParam(required = false) String q, Model model) {
        model.addAttribute("members", memberService.search(actorId, q).stream().map(MemberResponse::from).toList());
        model.addAttribute("q", q);
        return "members/list";
    }

    @GetMapping("/new")
    public String registerForm(Model model) {
        WebForms.formOrDefault(model, RegisterMemberRequest.class, () -> new RegisterMemberRequest("", "", "", ""));
        return "members/form";
    }

    @PostMapping
    public String register(@ActingUser Long actorId, @Valid @ModelAttribute("form") RegisterMemberRequest form,
                           BindingResult result, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            return "members/form";
        }
        Member member = memberService.register(actorId, form.firstName(), form.lastName(), form.email(), form.phone());
        redirect.addFlashAttribute("successMessage", member.getFullName() + " registered as "
                + member.getMemberCode() + ". Next step: sell a plan.");
        return "redirect:/members/" + member.getId();
    }

    /** The client signed the waiver on paper at the front desk: the receptionist records it. */
    @PostMapping("/{id}/waiver")
    public String paperWaiver(@ActingUser Long actorId, @PathVariable Long id, RedirectAttributes redirect) {
        Member member = memberService.recordPaperWaiver(actorId, id);
        redirect.addFlashAttribute("successMessage", "Paper waiver recorded for " + member.getFullName()
                + ". They can book classes now.");
        return "redirect:/members/" + id;
    }

    @GetMapping("/{id}")
    public String detail(@ActingUser Long actorId, @PathVariable Long id, Model model) {
        Member member = memberService.get(actorId, id);
        LocalDate today = LocalDate.now(clock);
        model.addAttribute("member", MemberResponse.from(member));
        model.addAttribute("bookings",
                bookingService.listForMember(actorId, id).stream().map(BookingResponse::from).toList());
        model.addAttribute("invoices", invoiceService.listForMember(actorId, member).stream()
                .map(invoice -> InvoiceResponse.from(invoice, today)).toList());
        return "members/detail";
    }
}
