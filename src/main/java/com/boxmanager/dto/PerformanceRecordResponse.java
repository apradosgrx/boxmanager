package com.boxmanager.dto;

import com.boxmanager.model.HyroxRecord;
import com.boxmanager.model.PerformanceRecord;
import com.boxmanager.model.Specialty;
import com.boxmanager.model.StrengthRecord;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** One record of either kind; fields of the other kind are left out of the JSON. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PerformanceRecordResponse(Long id, Specialty specialty, Long memberId, String memberName,
                                        Long coachId, String coachName, LocalDate date, String summary,
                                        List<Long> runSplitSeconds, List<Long> stationSeconds, Long totalSeconds,
                                        String lift, BigDecimal weightKg, Integer reps,
                                        BigDecimal estimatedOneRepMax) {

    public static PerformanceRecordResponse from(PerformanceRecord r) {
        List<Long> runs = null;
        List<Long> stations = null;
        Long total = null;
        String lift = null;
        BigDecimal weight = null;
        Integer reps = null;
        BigDecimal oneRepMax = null;
        if (r instanceof HyroxRecord hyrox) {
            runs = hyrox.getRunSplitSeconds();
            stations = hyrox.getStationSeconds();
            total = hyrox.totalTime().toSeconds();
        } else if (r instanceof StrengthRecord strength) {
            lift = strength.getLift();
            weight = strength.getWeightKg();
            reps = strength.getReps();
            oneRepMax = strength.estimateOneRepMax();
        }
        return new PerformanceRecordResponse(r.getId(), r.getSpecialty(), r.getMember().getId(),
                r.getMember().getFullName(), r.getCoach().getId(), r.getCoach().getFullName(), r.getRecordDate(),
                r.summary(), runs, stations, total, lift, weight, reps, oneRepMax);
    }
}
