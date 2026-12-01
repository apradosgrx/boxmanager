package com.boxmanager.controller.web;

import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.dto.RegisterClientRequest;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.model.Member;
import com.boxmanager.service.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Public sign-up page: a new client gives their name, email and a password, gets an account and is logged
 * in straight away. The email is their login name. Nobody is logged in yet, so there is no acting user:
 * {@link MemberService#signUp} is the only service call that needs none.
 */
@Controller
@RequestMapping("/register")
public class RegistrationWebController {

    private static final String ALREADY_SIGNED_IN =
            "You are already signed in. Log out first if you want to create another account.";

    private final MemberService memberService;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public RegistrationWebController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping
    public String form(Authentication authentication, Model model, RedirectAttributes redirect) {
        if (isLoggedIn(authentication)) {
            redirect.addFlashAttribute(SessionWebController.WARNING_MESSAGE, ALREADY_SIGNED_IN);
            return "redirect:/dashboard";
        }
        model.addAttribute(WebForms.FORM, new RegisterClientRequest("", "", "", "", "", "", false, false));
        return "register";
    }

    @PostMapping
    public String register(@Valid @ModelAttribute(WebForms.FORM) RegisterClientRequest form, BindingResult result,
                           Authentication authentication, HttpServletRequest request, HttpServletResponse response,
                           Model model, RedirectAttributes redirect) {
        if (isLoggedIn(authentication)) {
            // Somebody who is signed in must not switch to a new account without noticing.
            redirect.addFlashAttribute(SessionWebController.WARNING_MESSAGE, ALREADY_SIGNED_IN);
            return "redirect:/dashboard";
        }
        if (!form.password().equals(form.confirmPassword()) && !result.hasFieldErrors("confirmPassword")) {
            result.rejectValue("confirmPassword", "mismatch", "The two passwords are not the same");
        }
        if (!Boolean.TRUE.equals(form.acceptWaiver())) {
            result.rejectValue("acceptWaiver", "required", "You must accept the liability waiver to join");
        }
        if (!Boolean.TRUE.equals(form.acceptPrivacy())) {
            result.rejectValue("acceptPrivacy", "required", "You must agree to the use of your data to join");
        }
        if (!result.hasErrors()) {
            try {
                String email = form.email().trim();
                Member member = memberService.signUp(form.firstName().trim(), form.lastName().trim(), email,
                        form.phone(), email.toLowerCase(), form.password(), true);
                signIn(member, request, response);
                redirect.addFlashAttribute("successMessage", "Welcome to BoxManager, " + member.getFirstName()
                        + "! Your account is ready. Choose a plan to start booking classes.");
                return "redirect:/dashboard";
            } catch (InvalidRequestException e) {
                result.rejectValue("email", "taken", e.getMessage());
            }
        }
        return "register"; // the password fields are never filled in again by the template
    }

    /** Logs the new client in: puts them in the security context and saves it in the session. */
    private void signIn(Member member, HttpServletRequest request, HttpServletResponse response) {
        BoxManagerUserDetails user = BoxManagerUserDetails.from(member);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
        if (request.getSession(false) != null) {
            request.changeSessionId(); // a new session id after logging in (protects against session fixation)
        }
        contextRepository.saveContext(context, request, response);
    }

    private static boolean isLoggedIn(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }
}
