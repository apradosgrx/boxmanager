package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.CoachResponse;
import com.boxmanager.dto.CreateSessionRequest;
import com.boxmanager.dto.SessionResponse;
import com.boxmanager.model.ClassSession;
import com.boxmanager.model.Specialty;
import com.boxmanager.service.ScheduleGeneratorService;
import com.boxmanager.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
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
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Schedule pages: the weekly table (receptionist and coaches), and create/cancel a session
 * (receptionist; the service rejects anyone else).
 */
@Controller
@RequestMapping("/schedule")
public class ScheduleWebController {

    private final ScheduleService scheduleService;
    private final ScheduleGeneratorService generator;
    private final Clock clock;

    public ScheduleWebController(ScheduleService scheduleService, ScheduleGeneratorService generator, Clock clock) {
        this.scheduleService = scheduleService;
        this.generator = generator;
        this.clock = clock;
    }

    @GetMapping
    public String week(@ActingUser Long actorId,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week,
                       Model model) {
        LocalDate today = LocalDate.now(clock);
        LocalDate monday = (week == null ? today : week).with(DayOfWeek.MONDAY);
        List<SessionResponse> sessions = scheduleService.sessionsInWeekOf(actorId, monday).stream()
                .map(SessionResponse::from).toList();
        List<ScheduleDay> days = IntStream.range(0, 7)
                .mapToObj(monday::plusDays)
                .map(day -> new ScheduleDay(day, sessions.stream()
                        .filter(s -> s.start().toLocalDate().equals(day)).toList()))
                .toList();
        model.addAttribute("days", days);
        model.addAttribute("monday", monday);
        model.addAttribute("sunday", monday.plusDays(6));
        model.addAttribute("today", today);
        model.addAttribute("sessionCount", sessions.size());
        return "schedule/week";
    }

    @GetMapping("/new")
    public String newForm(@ActingUser Long actorId,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                          Model model) {
        LocalDate day = date == null ? LocalDate.now(clock).plusDays(1) : date;
        WebForms.formOrDefault(model, CreateSessionRequest.class,
                () -> new CreateSessionRequest(null, null, "", day.atTime(18, 0), 60, 12));
        addFormOptions(actorId, model);
        return "schedule/form";
    }

    @PostMapping
    public String create(@ActingUser Long actorId, @Valid @ModelAttribute("form") CreateSessionRequest form,
                         BindingResult result, Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addFormOptions(actorId, model);
            return "schedule/form";
        }
        ClassSession session = scheduleService.createSession(actorId, form.type(), form.coachId(), form.room(),
                form.start(), form.durationMinutes(), form.capacity());
        redirect.addFlashAttribute("successMessage", session.getType() + " class scheduled for "
                + WebFormat.when(session.getStart()) + " with " + session.getCoach().getFullName()
                + " in " + session.getRoom() + ".");
        return "redirect:/schedule?week=" + session.getStart().toLocalDate();
    }

    /** Fills the next weeks from the weekly template (only the missing classes are added). */
    @PostMapping("/generate")
    public String generate(@ActingUser Long actorId, @RequestParam(defaultValue = "4") int weeks,
                           RedirectAttributes redirect) {
        int created = generator.generate(actorId, weeks);
        redirect.addFlashAttribute("successMessage", created == 0
                ? "The next " + weeks + " weeks are already complete: nothing to add."
                : created + " class(es) added for the next " + weeks + " weeks.");
        return "redirect:/schedule";
    }

    @PostMapping("/{id}/cancel")
    public String cancel(@ActingUser Long actorId, @PathVariable Long id, RedirectAttributes redirect) {
        ClassSession session = scheduleService.cancelSession(actorId, id);
        redirect.addFlashAttribute("successMessage", "Session on " + WebFormat.when(session.getStart())
                + " cancelled. Booked members got their credit back and were notified.");
        return "redirect:/schedule?week=" + session.getStart().toLocalDate();
    }

    private void addFormOptions(Long actorId, Model model) {
        model.addAttribute("coaches", scheduleService.listCoaches(actorId).stream().map(CoachResponse::from).toList());
        model.addAttribute("specialties", Specialty.values());
    }
}
