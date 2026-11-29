package com.boxmanager.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/** Times in seconds, in race order: 8 runs and 8 stations. */
public record HyroxRecordRequest(
        @NotNull Long memberId,
        @NotNull Long coachId,
        @NotNull @PastOrPresent LocalDate date,
        @NotNull @Size(min = 8, max = 8) List<@NotNull @PositiveOrZero Long> runSplitSeconds,
        @NotNull @Size(min = 8, max = 8) List<@NotNull @PositiveOrZero Long> stationSeconds) {
}
