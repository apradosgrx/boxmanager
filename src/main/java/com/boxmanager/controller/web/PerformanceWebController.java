package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.dto.CoachResponse;
import com.boxmanager.dto.HyroxRecordRequest;
import com.boxmanager.dto.MemberResponse;
import com.boxmanager.dto.PerformanceRecordResponse;
import com.boxmanager.dto.StrengthRecordRequest;
import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.boxmanager.service.AccessControl;
import com.boxmanager.service.MemberService;
import com.boxmanager.service.PerformanceService;
import com.boxmanager.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * Performance pages (coaches). Both coaches can read a member's records; each coach only gets the
 * form of their own specialty: HYROX_COACH → /performance/hyrox, STRENGTH_COACH → /performance/strength
 * (business rule 7). The URL rules in {@link WebPage} block the other form, and PerformanceService
 * checks the role again when saving.
 */
@Controller
@RequestMapping("/performance")
public class PerformanceWebController {

    /** HYROX race order. Only labels for the form; the record stores 8 run splits and 8 station times. */
    static final List<String> STATIONS = List.of("SkiErg", "Sled Push", "Sled Pull", "Burpee Broad Jumps",
            "Rowing", "Farmers Carry", "Sandbag Lunges", "Wall Balls");
    static final List<String> LIFTS = List.of("Back Squat", "Front Squat", "Deadlift", "Bench Press",
            "Overhead Press", "Power Clean", "Snatch");

    private final PerformanceService performanceService;
    private final MemberService memberService;
    private final ScheduleService scheduleService;
    private final Clock clock;

    public PerformanceWebController(PerformanceService performanceService, MemberService memberService,
                                    ScheduleService scheduleService, Clock clock) {
        this.performanceService = performanceService;
        this.memberService = memberService;
        this.scheduleService = scheduleService;
        this.clock = clock;
    }

    /** Pick a member; with {@code memberId} the page lists their HYROX and strength records. */
    @GetMapping
    public String records(@ActingUser Long actorId, @AuthenticationPrincipal BoxManagerUserDetails user,
                          @RequestParam(required = false) Long memberId, Model model) {
        model.addAttribute("members", allMembers(actorId));
        model.addAttribute("mySpecialty", AccessControl.coachSpecialty(user.getRole()).orElse(null));
        if (memberId != null) {
            List<PerformanceRecordResponse> records = performanceService.listForMember(actorId, memberId).stream()
                    .map(PerformanceRecordResponse::from).toList();
            model.addAttribute("member", MemberResponse.from(memberService.get(actorId, memberId)));
            model.addAttribute("hyroxRecords", records.stream().filter(r -> r.specialty() == Specialty.HYROX).toList());
            model.addAttribute("strengthRecords",
                    records.stream().filter(r -> r.specialty() == Specialty.STRENGTH).toList());
            model.addAttribute("stations", STATIONS);
        }
        return "performance/list";
    }

    // ---------- HYROX (HYROX_COACH only) ----------

    @GetMapping("/hyrox/new")
    public String hyroxForm(@ActingUser Long actorId, @RequestParam(required = false) Long memberId, Model model) {
        WebForms.formOrDefault(model, HyroxRecordRequest.class, () -> new HyroxRecordRequest(memberId,
                defaultCoach(actorId, Specialty.HYROX), LocalDate.now(clock), emptyTimes(), emptyTimes()));
        addFormOptions(actorId, Specialty.HYROX, model);
        return "performance/hyrox-form";
    }

    @PostMapping("/hyrox")
    public String addHyrox(@ActingUser Long actorId, @Valid @ModelAttribute(WebForms.FORM) HyroxRecordRequest form,
                           BindingResult result, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addFormOptions(actorId, Specialty.HYROX, model);
            return "performance/hyrox-form";
        }
        HyroxRecord saved = performanceService.addHyroxRecord(actorId, form.memberId(), form.coachId(), form.date(),
                form.runSplitSeconds(), form.stationSeconds());
        redirect.addFlashAttribute("successMessage", "Record saved for " + saved.getMember().getFullName() + ": "
                + saved.summary() + ".");
        return redirectToRecords(saved.getMember().getId());
    }

    // ---------- strength (STRENGTH_COACH only) ----------

    @GetMapping("/strength/new")
    public String strengthForm(@ActingUser Long actorId, @RequestParam(required = false) Long memberId, Model model) {
        WebForms.formOrDefault(model, StrengthRecordRequest.class, () -> new StrengthRecordRequest(memberId,
                defaultCoach(actorId, Specialty.STRENGTH), LocalDate.now(clock), "", null, null));
        addFormOptions(actorId, Specialty.STRENGTH, model);
        return "performance/strength-form";
    }

    @PostMapping("/strength")
    public String addStrength(@ActingUser Long actorId,
                              @Valid @ModelAttribute(WebForms.FORM) StrengthRecordRequest form,
                              BindingResult result, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addFormOptions(actorId, Specialty.STRENGTH, model);
            return "performance/strength-form";
        }
        StrengthRecord saved = performanceService.addStrengthRecord(actorId, form.memberId(), form.coachId(),
                form.date(), form.lift().trim(), form.weightKg(), form.reps());
        redirect.addFlashAttribute("successMessage", "Record saved for " + saved.getMember().getFullName() + ": "
                + saved.summary() + ". Estimated 1RM: " + saved.estimateOneRepMax().toPlainString() + " kg.");
        return redirectToRecords(saved.getMember().getId());
    }

    // ---------- helpers ----------

    private void addFormOptions(Long actorId, Specialty specialty, Model model) {
        model.addAttribute("members", allMembers(actorId));
        model.addAttribute("coaches", coachesOf(actorId, specialty));
        model.addAttribute("stations", STATIONS);
        model.addAttribute("lifts", LIFTS);
        model.addAttribute("today", LocalDate.now(clock));
    }

    private List<MemberResponse> allMembers(Long actorId) {
        return memberService.search(actorId, null).stream().map(MemberResponse::from).toList();
    }

    private List<CoachResponse> coachesOf(Long actorId, Specialty specialty) {
        return scheduleService.listCoaches(actorId).stream().filter(c -> c.canTeach(specialty))
                .map(CoachResponse::from).toList();
    }

    /** Pre-selects the coach when the gym has only one coach of that specialty (as in the sample data). */
    private Long defaultCoach(Long actorId, Specialty specialty) {
        List<CoachResponse> coaches = coachesOf(actorId, specialty);
        return coaches.size() == 1 ? coaches.get(0).id() : null;
    }

    /** 8 empty inputs (a HYROX race has 8 runs and 8 stations). */
    private static List<Long> emptyTimes() {
        return Arrays.asList(new Long[HyroxRecord.RUN_COUNT]);
    }

    private static String redirectToRecords(Long memberId) {
        return "redirect:/performance?memberId=" + memberId;
    }
}
