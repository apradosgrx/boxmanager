package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.dto.ChangeRoleRequest;
import com.boxmanager.dto.UserResponse;
import com.boxmanager.model.AppUser;
import com.boxmanager.model.Role;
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
 * Users page (SYS_ADMIN): list the staff users and change their role. UserService checks the role,
 * refuses to change the admin's own role and writes the change to the audit log.
 */
@Controller
@RequestMapping("/users")
public class UserWebController {

    private final UserService userService;

    public UserWebController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public String list(@ActingUser Long actorId, @AuthenticationPrincipal BoxManagerUserDetails me, Model model) {
        model.addAttribute("users", userService.list(actorId).stream().map(UserResponse::from).toList());
        model.addAttribute("roles", Role.values());
        model.addAttribute("myId", me.getId());
        return "users/list";
    }

    @PostMapping("/{id}/role")
    public String changeRole(@ActingUser Long actorId, @PathVariable Long id,
                             @Valid @ModelAttribute(WebForms.FORM) ChangeRoleRequest form, BindingResult result,
                             RedirectAttributes redirect) {
        if (result.hasErrors()) {
            redirect.addFlashAttribute(WebExceptionHandler.ERROR_MESSAGE, "Choose the new role.");
            return "redirect:/users";
        }
        AppUser user = userService.changeRole(actorId, id, form.role());
        // Actions are checked against the database right away; the menu is built at login.
        redirect.addFlashAttribute("successMessage", user.getDisplayName() + " (" + user.getUsername()
                + ") is now " + user.getRole() + ". Their menu changes the next time they log in.");
        return "redirect:/users";
    }
}
