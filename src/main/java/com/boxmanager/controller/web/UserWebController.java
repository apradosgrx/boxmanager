package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.dto.UpdateUserRequest;
import com.boxmanager.dto.UserResponse;
import com.boxmanager.model.Person;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Users page (SYS_ADMIN): everybody with their role. The admin can edit a person's name and contact
 * details (Save) and delete a client (Delete). UserService checks the admin's permissions, refuses to
 * delete staff or a client who still owes money, and writes every change to the audit log.
 */
@Controller
@RequestMapping("/users")
public class UserWebController {

    private final UserService userService;
    private final DataExportService export;

    public UserWebController(UserService userService, DataExportService export) {
        this.userService = userService;
        this.export = export;
    }

    @GetMapping
    public String list(@ActingUser Long actorId, @AuthenticationPrincipal BoxManagerUserDetails me, Model model) {
        model.addAttribute("users", userService.list(actorId).stream().map(UserResponse::from).toList());
        model.addAttribute("myId", me.getId());
        return "users/list";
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
        userService.deleteClient(actorId, id);
        redirect.addFlashAttribute("successMessage", "The client was deleted. Their booked spots were offered "
                + "to the waitlist.");
        return "redirect:/users";
    }
}
