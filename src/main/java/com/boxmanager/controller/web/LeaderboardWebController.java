package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.service.LeaderboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/** The gym leaderboard page: a HYROX tab and a tab for each lift. Only clients who opted in appear. */
@Controller
@RequestMapping("/leaderboard")
public class LeaderboardWebController {

    private static final int TOP = 20;

    private final LeaderboardService leaderboard;

    public LeaderboardWebController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    @GetMapping
    public String board(@ActingUser Long actorId, @RequestParam(required = false) String lift, Model model) {
        List<String> lifts = leaderboard.lifts(actorId);
        boolean strengthTab = lift != null && !lift.isBlank();
        model.addAttribute("lifts", lifts);
        model.addAttribute("lift", strengthTab ? lift : null);
        if (strengthTab) {
            model.addAttribute("strength", leaderboard.strength(actorId, lift, TOP));
        } else {
            model.addAttribute("hyrox", leaderboard.hyrox(actorId, TOP));
        }
        return "leaderboard/index";
    }
}
