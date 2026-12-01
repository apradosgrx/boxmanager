package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.dto.UpdateUserRequest;
import com.boxmanager.dto.UserResponse;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.service.CoachHistoryService;
import com.boxmanager.service.DataExportService;
import com.boxmanager.service.UserService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

import java.util.Comparator;
import java.util.List;

/**
 * Users page (SYS_ADMIN): everybody with their role. The admin can edit a person's name and contact
 * details (Save) and delete a client (Delete). UserService checks the admin's permissions, refuses to
 * delete staff or a client who still owes money, and writes every change to the audit log.
 */
@Controller
@RequestMapping("/users")
public class UserWebController {

    private final UserService userService;
    private final CoachHistoryService coachHistoryService;
    private final DataExportService export;

    public UserWebController(UserService userService, CoachHistoryService coachHistoryService,
                             DataExportService export) {
        this.userService = userService;
        this.coachHistoryService = coachHistoryService;
        this.export = export;
    }

    /** Staff accounts are shown in this order: the administrator first. */
    private static final List<Role> STAFF_ORDER = List.of(Role.SYS_ADMIN, Role.RECEPTIONIST, Role.HYROX_COACH,
            Role.STRENGTH_COACH, Role.FINANCE);

    /**
     * Two groups, staff first and then clients, with one search box for both. Staff can be edited, given another
     * role and deleted, except administrator accounts (the admin's own included), which can never be deleted: there
     * must always be an admin left if something goes wrong with security.
     */
    @GetMapping
    public String list(@ActingUser Long actorId, @AuthenticationPrincipal BoxManagerUserDetails me,
                       @RequestParam(required = false) String q, Model model) {
        List<UserResponse> everybody = userService.list(actorId).stream().map(UserResponse::from).toList();
        String needle = q == null ? "" : q.trim().toLowerCase();
        List<UserResponse> staff = everybody.stream().filter(u -> u.role() != Role.CLIENT).filter(u -> matches(u, needle))
                .sorted(Comparator.comparingInt((UserResponse u) -> STAFF_ORDER.indexOf(u.role()))
                        .thenComparing(UserResponse::lastName)).toList();
        List<UserResponse> clients = everybody.stream().filter(u -> u.role() == Role.CLIENT).filter(u -> matches(u, needle))
                .sorted(Comparator.comparing(UserResponse::lastName).thenComparing(UserResponse::firstName)).toList();
        model.addAttribute("staff", staff);
        model.addAttribute("clients", clients);
        model.addAttribute("staffTotal", everybody.stream().filter(u -> u.role() != Role.CLIENT).count());
        model.addAttribute("clientsTotal", everybody.stream().filter(u -> u.role() == Role.CLIENT).count());
        model.addAttribute("owed", userService.outstandingByClient(actorId));
        model.addAttribute("coachesWithHistory", userService.coachesWithHistory(actorId));
        model.addAttribute("staffRoles", STAFF_ORDER);
        model.addAttribute("q", q == null ? "" : q.trim());
        model.addAttribute("myId", me.getId());
        return "users/list";
    }

    private static boolean matches(UserResponse user, String needle) {
        if (needle.isEmpty()) {
            return true;
        }
        String text = (user.displayName() + " " + user.email() + " " + (user.username() == null ? "" : user.username())
                + " " + (user.memberCode() == null ? "" : user.memberCode())).toLowerCase();
        return text.contains(needle);
    }

    @PostMapping("/{id}")
    public String update(@ActingUser Long actorId, @PathVariable Long id,
                         @Valid @ModelAttribute(WebForms.FORM) UpdateUserRequest form, BindingResult result,
                         RedirectAttributes redirect) {
        if (result.hasErrors()) {
            redirect.addFlashAttribute(WebExceptionHandler.ERROR_MESSAGE,
                    "Check the details: first and last name and a valid email are required.");
            return "redirect:/users";
        }
        Person person = userService.updateDetails(actorId, id, form.firstName(), form.lastName(), form.email(),
                form.phone());
        redirect.addFlashAttribute("successMessage", "Saved the details of " + person.getFullName() + ".");
        return "redirect:/users";
    }

    /** Writes the readable JSON copy of all the data now (admin only; checked by the service). */
    @PostMapping("/export")
    public String export(@ActingUser Long actorId, RedirectAttributes redirect) {
        redirect.addFlashAttribute("successMessage", "Data exported to " + export.exportNow(actorId) + ".");
        return "redirect:/users";
    }

    @PostMapping("/{id}/delete")
    public String delete(@ActingUser Long actorId, @PathVariable Long id, RedirectAttributes redirect) {
        userService.deleteUser(actorId, id);
        redirect.addFlashAttribute("successMessage", "The account was deleted. If it was a client, their booked "
                + "spots were offered to the waitlist.");
        return "redirect:/users";
    }

    /** Gives a staff member another role (the select in the Edit panel of a staff row). */
    @PostMapping("/{id}/role")
    public String changeRole(@ActingUser Long actorId, @PathVariable Long id, @RequestParam Role role,
                             RedirectAttributes redirect) {
        Person person = userService.changeStaffRole(actorId, id, role);
        redirect.addFlashAttribute("successMessage", person.getFullName() + " is now " + person.getRole().getLabel()
                + ". If they are signed in, the new role fully applies at their next login.");
        return "redirect:/users";
    }

    /** How a coach has been doing: classes taught, attendance, fill rate, cancellations. */
    @GetMapping("/{id}/history")
    public String coachHistory(@ActingUser Long actorId, @PathVariable Long id, Model model) {
        model.addAttribute("history", coachHistoryService.historyOf(actorId, id));
        return "users/coach-history";
    }
}
