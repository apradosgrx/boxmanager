package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.HyroxRecordRequest;
import com.boxmanager.dto.PerformanceRecordResponse;
import com.boxmanager.dto.StrengthRecordRequest;
import com.boxmanager.service.PerformanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/performance-records")
@Tag(name = "Performance")
public class PerformanceController {

    private final PerformanceService performanceService;

    public PerformanceController(PerformanceService performanceService) {
        this.performanceService = performanceService;
    }

    @GetMapping
    @Operation(summary = "Records of a member (coaches and SYS_ADMIN, or the client themself; not RECEPTIONIST)")
    public List<PerformanceRecordResponse> forMember(@ActingUser Long actorId, @RequestParam Long memberId) {
        return performanceService.listForMember(actorId, memberId).stream()
                .map(PerformanceRecordResponse::from).toList();
    }

    @PostMapping("/hyrox")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a HYROX record (HYROX_COACH only)")
    public PerformanceRecordResponse addHyrox(@ActingUser Long actorId, @Valid @RequestBody HyroxRecordRequest r) {
        return PerformanceRecordResponse.from(performanceService.addHyroxRecord(actorId, r.memberId(), r.coachId(),
                r.date(), r.runSplitSeconds(), r.stationSeconds()));
    }

    @PostMapping("/strength")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a strength record (STRENGTH_COACH only); returns the Epley 1RM estimate")
    public PerformanceRecordResponse addStrength(@ActingUser Long actorId,
                                                 @Valid @RequestBody StrengthRecordRequest r) {
        return PerformanceRecordResponse.from(performanceService.addStrengthRecord(actorId, r.memberId(),
                r.coachId(), r.date(), r.lift(), r.weightKg(), r.reps()));
    }
}
