package com.boxmanager.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record StrengthRecordRequest(
        @NotNull Long memberId,
        @NotNull Long coachId,
        @NotNull @PastOrPresent LocalDate date,
        @NotBlank String lift,
        @NotNull @Positive @Digits(integer = 4, fraction = 2) BigDecimal weightKg,
        @NotNull @Min(1) @Max(100) Integer reps) {
}
