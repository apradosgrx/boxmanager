package com.boxmanager.dto;

import com.boxmanager.model.Specialty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public record CreateSessionRequest(
        @NotNull Specialty type,
        @NotNull Long coachId,
        @NotBlank String room,
        @NotNull LocalDateTime start,
        @NotNull @Min(15) @Max(240) Integer durationMinutes,
        @NotNull @Min(1) @Max(100) Integer capacity) {
}
