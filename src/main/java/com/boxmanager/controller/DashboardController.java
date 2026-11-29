package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.DashboardResponse;
import com.boxmanager.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
@Tag(name = "Dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(summary = "Members, today's sessions, active waitlists and total outstanding balance")
    public DashboardResponse dashboard(@ActingUser Long actorId) {
        return DashboardResponse.from(dashboardService.summary(actorId));
    }
}
