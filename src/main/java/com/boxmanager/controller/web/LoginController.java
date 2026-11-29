package com.boxmanager.controller.web;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Login page, the start page and the 403 page. Spring Security handles POST /login and /logout. */
@Controller
public class LoginController {

    private final boolean showDemoAccounts;

    public LoginController(@Value("${boxmanager.ui.show-demo-accounts:true}") boolean showDemoAccounts) {
        this.showDemoAccounts = showDemoAccounts;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/login")
    public String login(Authentication authentication, Model model) {
        boolean loggedIn = authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        if (loggedIn) {
            return "redirect:/dashboard";
        }
        model.addAttribute("showDemoAccounts", showDemoAccounts);
        return "login";
    }

    /** Spring Security forwards here when a role opens a page it may not use. */
    @RequestMapping("/access-denied")
    public String accessDenied(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return "error/403";
    }
}
