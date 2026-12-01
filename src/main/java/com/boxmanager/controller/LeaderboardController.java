package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.service.LeaderboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/leaderboard")
@Tag(name = "Leaderboard")
public class LeaderboardController {

    private final LeaderboardService leaderboard;

    public LeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    @GetMapping("/hyrox")
    @Operation(summary = "Fastest HYROX times, one per client who opted in (clients, reception, coaches, admin)")
    public List<LeaderboardService.HyroxEntry> hyrox(@ActingUser Long actorId,
                                                     @RequestParam(defaultValue = "20") int limit) {
        return leaderboard.hyrox(actorId, Math.max(1, Math.min(limit, 100)));
    }

    @GetMapping("/lifts")
    @Operation(summary = "The lifts that have results on the leaderboard")
    public List<String> lifts(@ActingUser Long actorId) {
        return leaderboard.lifts(actorId);
    }

    @GetMapping("/strength")
    @Operation(summary = "Highest estimated 1RM of one lift, one per client who opted in")
    public List<LeaderboardService.StrengthEntry> strength(@ActingUser Long actorId, @RequestParam String lift,
                                                           @RequestParam(defaultValue = "20") int limit) {
        return leaderboard.strength(actorId, lift, Math.max(1, Math.min(limit, 100)));
    }
}
