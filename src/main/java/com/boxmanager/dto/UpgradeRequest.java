package com.boxmanager.dto;

import jakarta.validation.constraints.NotNull;

public record UpgradeRequest(@NotNull Long newPlanId) {
}
