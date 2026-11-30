package com.boxmanager.controller.web;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.service.PasswordResetService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** "Forgot password" and "choose a new password" pages. Both are public: nobody is logged in yet. */
@Controller
public class PasswordResetWebController {

    private final PasswordResetService passwordReset;

    public PasswordResetWebController(PasswordResetService passwordReset) {
        this.passwordReset = passwordReset;
    }

    @GetMapping("/forgot-password")
    public String forgotForm() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgot(@RequestParam String email, RedirectAttributes redirect) {
        passwordReset.requestReset(email);
        // The same answer for every e-mail, so the page does not reveal who has an account.
        redirect.addFlashAttribute("successMessage", "If that e-mail belongs to an account, we sent a link to "
                + "choose a new password. It works for one hour.");
        return "redirect:/login";
    }

    @GetMapping("/reset-password")
    public String resetForm(@RequestParam(required = false) String token, Model model) {
        model.addAttribute("token", token == null ? "" : token);
        model.addAttribute("valid", passwordReset.isValid(token));
        return "reset-password";
    }

    @PostMapping("/reset-password")
    public String reset(@RequestParam String token, @RequestParam String password, @RequestParam String confirmPassword,
                        Model model, RedirectAttributes redirect) {
        String problem = null;
        if (!password.equals(confirmPassword)) {
            problem = "The two passwords are not the same";
        } else {
            try {
                passwordReset.reset(token, password);
            } catch (InvalidRequestException e) {
                problem = e.getMessage();
            }
        }
        if (problem != null) {
            model.addAttribute("token", token);
            model.addAttribute("valid", passwordReset.isValid(token));
            model.addAttribute("errorMessage", problem);
            return "reset-password";
        }
        redirect.addFlashAttribute("successMessage", "Your password was changed. You can sign in now.");
        return "redirect:/login";
    }
}
