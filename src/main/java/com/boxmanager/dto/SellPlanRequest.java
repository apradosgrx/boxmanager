package com.boxmanager.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** {@code startDate} is optional; today is used when it is missing. */
public record SellPlanRequest(@NotNull Long planId, LocalDate startDate) {
}
