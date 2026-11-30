package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.model.Role;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.boxmanager.dto.DashboardResponse;
import com.boxmanager.service.DashboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.Clock;
import java.time.LocalDate;

/** Dashboard page. Calls the same service as GET /api/dashboard; the logged-in user is the actor. */
@Controller
public class DashboardWebController {

    private final DashboardService dashboardService;
    private final Clock clock;

    public DashboardWebController(DashboardService dashboardService, Clock clock) {
        this.dashboardService = dashboardService;
        this.clock = clock;
    }

    @GetMapping("/dashboard")
    public String dashboard(@ActingUser Long actorId, @AuthenticationPrincipal BoxManagerUserDetails user,
                            Model model) {
        if (user.getRole() == Role.CLIENT) {
            return "redirect:/my/home"; // the gym-wide totals are for staff only
        }
        model.addAttribute("dashboard", DashboardResponse.from(dashboardService.summary(actorId)));
        model.addAttribute("today", LocalDate.now(clock));
        return "dashboard";
    }
}
