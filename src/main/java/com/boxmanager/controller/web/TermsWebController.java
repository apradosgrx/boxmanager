package com.boxmanager.controller.web;

import com.boxmanager.model.Waiver;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** The waiver and data-protection text. Public: it is linked from the sign-up form. */
@Controller
public class TermsWebController {

    @GetMapping("/terms")
    public String terms(Model model) {
        model.addAttribute("version", Waiver.CURRENT_VERSION);
        return "terms";
    }
}
